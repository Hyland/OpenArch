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
package com.hyland.openarch.rest.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.autoconfiguration.NativeUploadStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.BlobStoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.SimpleTransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.keyvalueblob.KeyValueBlobTransientStore;
import com.hyland.openarch.rest.upload.test.NativeUploadStoreTestConfiguration;
import com.hyland.openarch.rest.upload.handler.UploadHandlerConfig;
import com.hyland.openarch.rest.upload.handler.LegacyDefaultUploadHandler;
import com.hyland.openarch.rest.LegacyRestDocumentRuntimeServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class NativeUploadStoreConfigurationTest {

    @Test
    void nativeUploadHandlerRequiresTransientStoreService(@TempDir Path directory) {
        var stores = new StaticListableBeanFactory().getBeanProvider(TransientStoreService.class);
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new UploadHandlerConfig().handler(stores, directory,
                    new MockEnvironment().withProperty("openarch.runtime.mode", "native")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("TransientStoreService bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void preservesUploadStoreNamespacesTtlsAndManagedTransientBytes(@TempDir Path directory) {
        try (var legacy = mockStatic(Framework.class)) {
            runner(directory).withPropertyValues("openarch.runtime.mode=native").run(context -> {
                assertThat(context).hasNotFailed();
                var definition = context.getBean("uploadTransientStoreDefinition", TransientStoreConfiguration.class);
                var descriptor = definition.descriptor();
                assertThat(descriptor.getName()).isEqualTo("uploadTransientStore");
                assertThat(descriptor.getFirstLevelTTL()).isEqualTo(4320);
                assertThat(descriptor.getSecondLevelTTL()).isEqualTo(60);
                assertThat(descriptor.getAbsoluteMaxSizeMB()).isEqualTo(-1);
                assertThat(descriptor.getProperties()).containsEntry("keyValueStore", "uploadTransientKV")
                        .containsEntry("blobProvider", "uploadTransientBlobProvider");
                var blobs = context.getBean(BlobService.class);
                assertThat(context.getBean("uploadTransientBlobProvider", BlobProviderConfiguration.class).factory())
                        .isSameAs(context.getBean("defaultBlobProvider", BlobProviderConfiguration.class).factory());
                assertThat(context.getBean("uploadTransientBlobProvider", BlobProviderConfiguration.class).properties())
                        .containsEntry("custom-setting", "preserved");
                var provider = blobs.getBlobProvider("uploadTransientBlobProvider");
                assertThat(provider).isInstanceOf(LocalBlobProvider.class);
                assertThat(provider.isTransient()).isTrue();
                var store = context.getBean(TransientStoreService.class).getStore("uploadTransientStore");
                assertThat(store).isInstanceOf(KeyValueBlobTransientStore.class);
                store.putParameter("item", "state", "ready");
                store.putBlob("item", new StringBlob("native upload bytes"));
                assertThat(context.getBean(KeyValueService.class).getKeyValueStore("uploadTransientKV").get("item.params"))
                        .isNotNull();
                assertThat(store.getBlob("item").getString()).isEqualTo("native upload bytes");
                try (var files = Files.walk(directory.resolve("binaries/uploadTransient"))) {
                    assertThat(files.anyMatch(Files::isRegularFile)).isTrue();
                }
                store.remove("item");
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void bindsOriginalMinuteBasedDeploymentProperties(@TempDir Path directory) {
        runner(directory).withPropertyValues("openarch.runtime.mode=native", "nuxeo.upload.handler.store.ttl=87",
                "nuxeo.upload.handler.store.ttl2=34").run(context -> {
                    assertThat(context).hasNotFailed();
                    var config = context.getBean("uploadTransientStoreDefinition",
                            TransientStoreConfiguration.class).descriptor();
                    assertThat(config.getFirstLevelTTL()).isEqualTo(87);
                    assertThat(config.getSecondLevelTTL()).isEqualTo(34);
                });
    }

    @Test
    void honorsExplicitStoreOverridesWithoutDuplicatingTheName(@TempDir Path directory) {
        runner(directory).withUserConfiguration(NativeUploadStoreTestConfiguration.class)
                .withPropertyValues("openarch.runtime.mode=native").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(TransientStoreConfiguration.class)).hasSize(1);
                    assertThat(context.getBean(TransientStoreService.class).getStore("uploadTransientStore"))
                            .isInstanceOf(SimpleTransientStore.class);
                });
    }

    @Test
    void rejectsUnbindableTtlInsteadOfSilentlyUsingTheDefault(@TempDir Path directory) {
        runner(directory).withPropertyValues("openarch.runtime.mode=native", "nuxeo.upload.handler.store.ttl=invalid")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void doesNotRegisterASecondStoreInLegacyMode(@TempDir Path directory) {
        runner(directory).withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean("uploadTransientStoreDefinition").hasBean("uploadTransientBlobProvider");
            assertThat(context.getBean("uploadTransientBlobProvider", BlobProviderConfiguration.class).properties())
                    .containsEntry("transient", "true").containsEntry("keyStrategy", "managed")
                    .doesNotContainKey("custom-setting");
        });
    }

    @Test
    void legacyUploadHandlerResolvesItsStoreThroughTheCompatibilityAdapter(@TempDir Path directory) throws Exception {
        var stores = mock(TransientStoreService.class);
        var store = mock(TransientStore.class);
        when(stores.getStore("uploadTransientStore")).thenReturn(store);
        try (var legacy = mockStatic(LegacyRestDocumentRuntimeServices.class)) {
            legacy.when(() -> LegacyRestDocumentRuntimeServices.getService(TransientStoreService.class))
                    .thenReturn(stores);
            var serviceProvider = new StaticListableBeanFactory().getBeanProvider(TransientStoreService.class);
            var handler = new UploadHandlerConfig().handler(serviceProvider, directory,
                    new MockEnvironment().withProperty("openarch.runtime.mode", "legacy"));
            assertThat(handler).isInstanceOf(LegacyDefaultUploadHandler.class);
            assertThat(handler.getTransientStore()).isSameAs(store);
            legacy.verify(() -> LegacyRestDocumentRuntimeServices.getService(TransientStoreService.class));
        }
    }

    private ApplicationContextRunner runner(Path directory) {
        return new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                BlobServiceAutoConfiguration.class, BlobStoreServicesAutoConfiguration.class,
                TransientStoreAutoConfiguration.class, NativeUploadStoreAutoConfiguration.class))
                .withUserConfiguration(Storage.class)
                .withPropertyValues("nuxeo.tmp.dir=" + directory, "nuxeo.binarystores.root=" + directory);
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        BlobProviderConfiguration defaultBlobProvider(BlobStoreServices services,
                @Value("${nuxeo.tmp.dir}") Path directory) {
            return new BlobProviderConfiguration("default", () -> new LocalBlobProvider(services, directory),
                    Map.of("path", "default", "custom-setting", "preserved"));
        }
    }
}
