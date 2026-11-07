/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.hyland.openarch.ecm.core.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.binary.BinaryGarbageCollector;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.Framework;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;

class DocumentBlobServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
            .withConfiguration(
                    AutoConfigurations.of(RepositoryManagerAutoConfiguration.class, DocumentBlobServiceAutoConfiguration.class));

    @Test
    void managedKeyReuseUsesInjectedProvidersAndRetainsGarbageCollectionProtection() {
        var blobs = mock(BlobService.class);
        var provider = mock(BlobProvider.class);
        var garbageCollector = mock(BinaryGarbageCollector.class);
        var blob = mock(ManagedBlob.class);
        var document = mock(InternalDocument.class);
        when(blobs.getBlobProvider("default")).thenReturn(provider);
        when(blobs.getBlobKeyReplacement("default", "original")).thenReturn("replacement");
        when(provider.getBinaryGarbageCollector()).thenReturn(garbageCollector);
        when(garbageCollector.markForWrite("replacement")).thenReturn(true);
        when(blob.getProviderId()).thenReturn("default");
        when(blob.getKey()).thenReturn("original");
        when(document.getRepositoryName()).thenReturn("default");
        runner.withBean(BlobService.class, () -> blobs)
              .withBean(Repository.class, () -> repository("default")).run(context -> {
                  var service = context.getBean(DocumentBlobService.class);
                  assertThat(service.writeBlob(blob, document, "file")).isEqualTo("replacement");
                  verify(garbageCollector).markForWrite("replacement");
                  verify(provider, never()).writeBlob(any(BlobContext.class));
              });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void defaultDispatchersDoNotShareRepositoryMetadataAcrossContexts(String mode) {
        var blobs = mock(BlobService.class);
        var modeRunner = runner.withPropertyValues("openarch.runtime.mode=" + mode);
        modeRunner.withBean(BlobService.class, () -> blobs).withBean(Repository.class, () -> repository("first"))
              .run(first -> modeRunner.withBean(BlobService.class, () -> blobs)
                                  .withBean(Repository.class, () -> repository("second")).run(second -> {
                                      var firstDispatcher = first.getBean(BlobDispatcher.class);
                                      var secondDispatcher = second.getBean(BlobDispatcher.class);
                                      assertThat(firstDispatcher).isNotSameAs(secondDispatcher);
                                      assertThat(firstDispatcher.getBlobProviderIds()).containsExactly("first");
                                      assertThat(secondDispatcher.getBlobProviderIds()).containsExactly("second");
                                  }));
    }

    @Test
    void compatibilityBindingStartsOnceWithoutAcquiringTheProviderOwner() {
        try (var framework = mockStatic(Framework.class)) {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(RepositoryManagerAutoConfiguration.class,
                            DocumentBlobServiceAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=legacy")
                    .withBean(Repository.class, () -> repository("default"))
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBeanFactory().containsSingleton("legacyDocumentBlobService")).isFalse();
                        var binding = context.getBean("legacyDocumentBlobServiceBinding", LegacyServiceBinding.class);
                        var service = (DocumentBlobServiceImpl) binding.resolve();
                        assertThat(service.blobDispatcher).isSameAs(context.getBean(BlobDispatcher.class));
                        assertThat(binding.resolve()).isSameAs(service);
                        context.getBean("legacyDocumentBlobStartup", ApplicationRunner.class)
                                .run(new DefaultApplicationArguments());
                        assertThat(binding.resolve()).isSameAs(service);
                        framework.verifyNoInteractions();

                        var blobs = mock(BlobService.class);
                        framework.when(() -> Framework.getService(BlobService.class)).thenReturn(blobs);
                        assertThat(service.getBlobService()).isSameAs(blobs);
                        framework.verify(() -> Framework.getService(BlobService.class));
                    });
        }
    }

    @Test
    void compatibilityOverrideIsBoundWithoutDefaultDispatcherOrStartup() {
        var supplied = mock(DocumentBlobService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(DocumentBlobServiceAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(DocumentBlobService.class, () -> supplied).run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(BlobDispatcher.class)
                            .doesNotHaveBean("legacyDocumentBlobStartup");
                    assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
                });
    }

    @Test
    void usesAnApplicationDispatcherWithoutReinitializingIt() {
        var dispatcher = mock(BlobDispatcher.class);
        runner.withBean(BlobService.class, () -> mock(BlobService.class))
              .withBean(BlobDispatcher.class, () -> dispatcher).run(context -> {
                  assertThat(context.getBean(DocumentBlobServiceImpl.class).blobDispatcher).isSameAs(dispatcher);
                  verify(dispatcher, never()).initialize(any());
              });
    }

    @Test
    void backsOffWithoutCreatingDispatcherDependenciesForAnApplicationService() {
        var supplied = mock(DocumentBlobService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(DocumentBlobServiceAutoConfiguration.class))
                                     .withBean(DocumentBlobService.class, () -> supplied).run(context -> {
                                         assertThat(context.getBean(DocumentBlobService.class)).isSameAs(supplied);
                                         assertThat(context).doesNotHaveBean(BlobDispatcher.class);
                                     });
    }

    private static Repository repository(String name) {
        return new Repository(name, name, true, false, null, new PoolConfiguration());
    }
}
