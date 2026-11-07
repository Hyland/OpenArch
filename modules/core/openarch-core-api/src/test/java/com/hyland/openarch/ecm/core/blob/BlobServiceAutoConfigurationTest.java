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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;

import com.hyland.openarch.ecm.core.blob.config.BlobDeletionProperties;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class BlobServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class));

    @Test
    void createsProvidersLazilyAndCopiesNamespacedAndTransientProperties() {
        var creations = new AtomicInteger();
        runner.withBean(BlobProviderConfiguration.class, () -> new BlobProviderConfiguration("default", () -> {
            creations.incrementAndGet();
            return new DummyBlobProvider();
        }, Map.of("kind", "main"))).run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(BlobService.class);
            assertThat(creations).hasValue(0);
            BlobProvider base = service.getBlobProvider("default");
            BlobProvider namespaced = service.getBlobProviderWithNamespace("other", "default");
            BlobProvider transientProvider = service.getBlobProviderWithNamespace("transient-test", "default");
            assertThat(service.getBlobProvider("default")).isSameAs(base);
            assertThat(namespaced).isNotSameAs(base);
            assertThat(namespaced.getProperties()).containsEntry("namespace", "other").containsEntry("kind", "main");
            assertThat(base.getProperties()).doesNotContainKey("namespace").doesNotContainKey("transient");
            assertThat(transientProvider.isTransient()).isTrue();
            String key = base.writeBlob(new StringBlob("native content"));
            var info = new BlobInfo();
            info.setKey(key);
            assertThat(base.readBlob(info).getString()).isEqualTo("native content");
            assertThatThrownBy(() -> namespaced.readBlob(info)).isInstanceOf(java.io.IOException.class);
            assertThat(creations).hasValue(3);
            assertThat(Framework.isInitialized()).isFalse();
        });
    }

    @Test
    void usesTheInjectedKeyValueServiceForReplacementMappings() {
        runner.run(context -> {
            var service = context.getBean(BlobService.class);
            assertThat(service.getBlobKeyReplacement("provider", "old")).isEqualTo("old");
            service.setBlobKeyReplacement("provider", "old", "new");
            assertThat(service.getBlobKeyReplacement("provider", "old")).isEqualTo("new");
            assertThat(Framework.isInitialized()).isFalse();
        });
    }

    @Test
    void bindsTheExistingCompoundDelaySyntaxWithoutGlobalConversionChanges() {
        runner.withPropertyValues("nuxeo.blobmanager.delete.delay=1h30m").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(BlobDeletionProperties.class).getDelay()).isEqualTo(Duration.ofMinutes(90));
        });
    }

    @Test
    void deletesAtTheExactConfiguredAgeButNotBeforeIt() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC);
        var deleted = new ArrayList<String>();
        try (var keyValues = new DefaultKeyValueService(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
                var service = new BlobServiceImpl(List.of(), keyValues, Duration.ofMinutes(2), clock) {
                    @Override
                    protected void deleteBlob(String key) {
                        deleted.add(key);
                    }
                }) {
            var store = keyValues.getKeyValueStore("blobToDelete");
            long threshold = clock.millis() - Duration.ofMinutes(2).toMillis();
            store.put("provider:older", threshold - 1);
            store.put("provider:at-threshold", threshold);
            store.put("provider:newer", threshold + 1);
            service.deleteBlobsMarkedForDeletion();
            assertThat(deleted).containsExactlyInAnyOrder("provider:older", "provider:at-threshold");
            assertThat(store.getLong("provider:newer")).isEqualTo(threshold + 1);
            assertThat(Framework.isInitialized()).isFalse();
        }
    }

    @Test
    void closesEveryCreatedProviderOnceEvenIfAnotherCloseFails() throws Exception {
        BlobProvider first = mock(BlobProvider.class);
        BlobProvider second = mock(BlobProvider.class);
        doThrow(new IllegalStateException("close failure")).when(first).close();
        var keyValues = new DefaultKeyValueService(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        try (keyValues) {
            var service = new BlobServiceImpl(List.of(
                    new BlobProviderConfiguration("first", () -> first, Map.of()),
                    new BlobProviderConfiguration("second", () -> second, Map.of())), keyValues, Duration.ofHours(1));
            service.getBlobProviders();
            assertThatThrownBy(service::close).isInstanceOf(RuntimeException.class).hasMessageContaining("close");
            service.close();
            verify(first, times(1)).close();
            verify(second, times(1)).close();
            assertThatThrownBy(() -> service.getBlobProvider("first")).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void closesAProviderWhoseInitializationFailsWithoutCachingIt() throws Exception {
        BlobProvider provider = mock(BlobProvider.class);
        doThrow(new java.io.IOException("initialization failure")).when(provider).initialize("broken", Map.of());
        runner.withBean(BlobProviderConfiguration.class,
                () -> new BlobProviderConfiguration("broken", () -> provider, Map.of())).run(context -> {
                    assertThatThrownBy(() -> context.getBean(BlobService.class).getBlobProvider("broken"))
                            .isInstanceOf(RuntimeException.class).hasMessageContaining("broken");
                });
        verify(provider, times(1)).close();
    }

    @Test
    void rejectsDuplicateProviderNames() {
        var definition = new BlobProviderConfiguration("duplicate", DummyBlobProvider::new, Map.of());
        runner.withBean("first", BlobProviderConfiguration.class, () -> definition)
              .withBean("second", BlobProviderConfiguration.class, () -> definition).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate blob provider");
              });
    }

    @Test
    void closesProvidersWithTheContext() {
        BlobProvider provider = mock(BlobProvider.class);
        var service = new AtomicReference<BlobService>();
        runner.withBean(BlobProviderConfiguration.class,
                () -> new BlobProviderConfiguration("provider", () -> provider, Map.of())).run(context -> {
                    service.set(context.getBean(BlobService.class));
                    service.get().getBlobProvider("provider");
                });
        verify(provider, times(1)).close();
        assertThatThrownBy(() -> service.get().getBlobProvider("provider")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void compatibilityBindingDefersTheXmlCatalogAndUsesSuppliedKeyValues() {
        var provider = mock(BlobProvider.class);
        var service = new AtomicReference<BlobServiceImpl>();
        try (var catalog = mockStatic(LegacyBlobProviderRuntimeServices.class);
                var framework = mockStatic(Framework.class)) {
            catalog.when(LegacyBlobProviderRuntimeServices::configurations)
                    .thenReturn(List.of(new BlobProviderConfiguration("default", () -> provider, Map.of())));
            runner.withPropertyValues("openarch.runtime.mode=legacy", "nuxeo.blobmanager.delete.delay=2h")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBeanFactory().containsSingleton("legacyBlobService")).isFalse();
                        var binding = context.getBean("legacyBlobServiceBinding", LegacyServiceBinding.class);
                        service.set((BlobServiceImpl) binding.resolve());
                        assertThat(binding.resolve()).isSameAs(service.get());
                        context.getBean("legacyBlobStartup", ApplicationRunner.class).run(new DefaultApplicationArguments());
                        catalog.verifyNoInteractions();
                        service.get().setBlobKeyReplacement("default", "old", "new");
                        assertThat(service.get().getBlobKeyReplacement("default", "old")).isEqualTo("new");
                        service.get().markBlobForDeletion("default", "old");
                        assertThat(context.getBean(KeyValueService.class).getKeyValueStore("blobToDelete")
                                .getLong("default:old")).isNotNull();
                        catalog.verifyNoInteractions();
                        assertThat(service.get().getBlobProvider("default")).isSameAs(provider);
                        catalog.verify(LegacyBlobProviderRuntimeServices::configurations);
                        framework.verifyNoInteractions();
                    });
            verify(provider, times(1)).close();
            assertThatThrownBy(() -> service.get().getBlobProvider("default")).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void compatibilityOverrideIsBoundWithoutStartingOrReadingTheDefaultCatalog() {
        var supplied = mock(BlobService.class);
        try (var catalog = mockStatic(LegacyBlobProviderRuntimeServices.class)) {
            runner.withPropertyValues("openarch.runtime.mode=legacy").withBean(BlobService.class, () -> supplied)
                    .run(context -> {
                        assertThat(context).hasNotFailed().doesNotHaveBean("legacyBlobService")
                                .doesNotHaveBean("legacyBlobStartup");
                        assertThat(context.getBean("legacyBlobServiceBinding", LegacyServiceBinding.class).resolve())
                                .isSameAs(supplied);
                        catalog.verifyNoInteractions();
                    });
        }
    }

    @Test
    void deferredCatalogRejectsDuplicateNamesAtFirstProviderUse() {
        var definition = new BlobProviderConfiguration("duplicate", DummyBlobProvider::new, Map.of());
        try (var keyValues = new DefaultKeyValueService(List.of(
                new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
                var service = new BlobServiceImpl(() -> List.of(definition, definition), keyValues, Duration.ofHours(1))) {
            service.start();
            assertThatThrownBy(() -> service.getBlobProvider("duplicate")).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Duplicate blob provider");
        }
    }

    @Test
    void missingSuppliedStoresFailInsteadOfSilentlyDiscardingDeletionAndReplacementWrites() {
        try (var service = new BlobServiceImpl(List.of(), mock(KeyValueService.class), Duration.ofHours(1))) {
            assertThatThrownBy(() -> service.markBlobForDeletion("default", "key"))
                    .isInstanceOf(NullPointerException.class).hasMessageContaining("Blob deletion store");
            assertThatThrownBy(() -> service.setBlobKeyReplacement("default", "old", "new"))
                    .isInstanceOf(NullPointerException.class).hasMessageContaining("Blob key replacement store");
        }
    }
}
