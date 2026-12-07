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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;

import com.hyland.openarch.autoconfiguration.MalwareScanAutoConfiguration;
import com.hyland.openarch.autoconfiguration.UploadStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobProviderOptions;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.config.BlobStoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.SimpleTransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.keyvalueblob.KeyValueBlobTransientStore;
import com.hyland.openarch.rest.upload.test.UploadStoreTestConfiguration;
import com.hyland.openarch.rest.upload.handler.UploadHandlerConfig;
import com.hyland.openarch.rest.upload.malware.MalwareScanSettings;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;
import com.hyland.openarch.rest.upload.handler.DefaultUploadHandler;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class UploadStoreConfigurationTest {

    @Test
    void uploadHandlerRequiresTransientStoreService() {
        new ApplicationContextRunner().withUserConfiguration(UploadHandlerConfig.class)
                .withConfiguration(AutoConfigurations.of(MalwareScanAutoConfiguration.class))
                .withBean("uploadTransientStoreDefinition", TransientStoreConfiguration.class,
                        () -> mock(TransientStoreConfiguration.class))
                .withBean("uploadTransientBlobProvider", BlobProviderConfiguration.class,
                        () -> mock(BlobProviderConfiguration.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasStackTraceContaining(TransientStoreService.class.getName()));
    }

    @Test
    void preservesUploadStoreNamespacesTtlsAndManagedTransientBytes(@TempDir Path directory) {
        runner(directory).run(context -> {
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
                    .doesNotContainKey("custom-setting");
            var provider = blobs.getBlobProvider("uploadTransientBlobProvider");
            assertThat(provider).isInstanceOf(LocalBlobProvider.class);
            assertThat(provider.isTransient()).isTrue();
            var store = context.getBean(TransientStoreService.class).getStore("uploadTransientStore");
            assertThat(store).isInstanceOf(KeyValueBlobTransientStore.class);
            store.putParameter("item", "state", "ready");
            store.putBlob("item", new StringBlob("integration upload bytes"));
            assertThat(context.getBean(KeyValueService.class).getKeyValueStore("uploadTransientKV").get("item.params"))
                    .isNotNull();
            assertThat(store.getBlob("item").getString()).isEqualTo("integration upload bytes");
            try (var files = Files.walk(directory.resolve("binaries/uploadTransient"))) {
                assertThat(files.anyMatch(Files::isRegularFile)).isTrue();
            }
            store.remove("item");
        });
    }

    @Test
    void uploadProviderInheritsOnlyStorageConnectionSettings(@TempDir Path directory) {
        var connectionSettings = Map.of("bucket", "storage-bucket", "roleArn", "storage-role",
                "pathstyleaccess", "true", "account.name", "storage-account", "account.key", "test-storage-key",
                "container", "storage-container", "endpoint", "http://localhost:10000", "createContainer", "true");
        var properties = new HashMap<>(connectionSettings);
        properties.putAll(Map.of("record", "true", "key", "repository-key", "namespace", "repository",
                "bucket.prefix", "repository/", "path", "repository", "keyStrategy", "digest",
                "custom-setting", "repository-only"));
        var defaults = new BlobProviderConfiguration("default", () -> mock(LocalBlobProvider.class), properties);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(UploadStoreAutoConfiguration.class,
                MalwareScanAutoConfiguration.class))
                .withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withBean(KeyValueService.class, () -> mock(KeyValueService.class))
                .withBean(BlobService.class, () -> mock(BlobService.class))
                .withPropertyValues("nuxeo.binarystores.root=" + directory)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var uploads = context.getBean("uploadTransientBlobProvider", BlobProviderConfiguration.class);
                    assertThat(uploads.factory()).isSameAs(defaults.factory());
                    assertThat(uploads.properties()).hasSize(connectionSettings.size() + 5)
                            .containsAllEntriesOf(connectionSettings)
                            .containsEntry("path", directory.resolve("binaries/uploadTransient").toString())
                            .containsEntry("bucket.prefix", "uploadTransient/")
                            .containsEntry("transient", "true")
                            .containsEntry("keyStrategy", "random")
                            .containsEntry(BlobProviderOptions.MALWARE_SCAN, "false")
                            .doesNotContainKeys("record", "key", "namespace", "custom-setting");
                });
    }

    @Test
    void uploadProviderIsScannedForMalwareWhenEnabled(@TempDir Path directory) {
        var defaults = new BlobProviderConfiguration("default", () -> mock(LocalBlobProvider.class), Map.of());
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(UploadStoreAutoConfiguration.class,
                MalwareScanAutoConfiguration.class))
                .withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withBean(KeyValueService.class, () -> mock(KeyValueService.class))
                .withBean(BlobService.class, () -> mock(BlobService.class))
                .withPropertyValues("nuxeo.binarystores.root=" + directory,
                        MalwareScanSettings.ENABLED_PROPERTY + "=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var uploads = context.getBean("uploadTransientBlobProvider", BlobProviderConfiguration.class);
                    assertThat(uploads.properties()).containsEntry(BlobProviderOptions.MALWARE_SCAN,
                            "true");
                });
    }

    @Test
    void scannedUploadProviderMustStoreEachBlobUnderAKeyOfItsOwn(@TempDir Path directory) {
        // e.g. replaced by another bean that keeps the key of a direct upload, chosen by the client
        var uploads = new BlobProviderConfiguration("uploadTransientBlobProvider",
                () -> mock(LocalBlobProvider.class), Map.of("keyStrategy", "managed"));
        uploadStoreWith(directory, uploads).withPropertyValues(MalwareScanSettings.ENABLED_PROPERTY + "=true")
                .run(context -> assertThat(context).hasFailed()
                .getFailure()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("uploadTransientBlobProvider")
                .hasMessageContaining("keyStrategy=random"));
    }

    @Test
    void unscannedUploadProviderMayKeepTheKeysOfManagedBlobs(@TempDir Path directory) {
        var uploads = new BlobProviderConfiguration("uploadTransientBlobProvider",
                () -> mock(LocalBlobProvider.class), Map.of("keyStrategy", "managed"));
        uploadStoreWith(directory, uploads).run(context -> assertThat(context).hasNotFailed());
    }

    protected static ApplicationContextRunner uploadStoreWith(Path directory, BlobProviderConfiguration uploads) {
        var defaults = new BlobProviderConfiguration("default", () -> mock(LocalBlobProvider.class), Map.of());
        return new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(
                UploadStoreAutoConfiguration.class, MalwareScanAutoConfiguration.class))
                .withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withBean("uploadTransientBlobProvider", BlobProviderConfiguration.class, () -> uploads)
                .withBean(KeyValueService.class, () -> mock(KeyValueService.class))
                .withBean(BlobService.class, () -> mock(BlobService.class))
                .withPropertyValues("nuxeo.binarystores.root=" + directory);
    }

    @Test
    void uploadProviderDoesNotInheritTheRepositoryBinaryManagerKey(@TempDir Path directory) {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                DefaultLocalBlobProviderAutoConfiguration.class, BlobServiceAutoConfiguration.class,
                BlobStoreServicesAutoConfiguration.class, TransientStoreAutoConfiguration.class,
                UploadStoreAutoConfiguration.class, MalwareScanAutoConfiguration.class))
                .withPropertyValues("nuxeo.binarystores.root=" + directory, "nuxeo.data.dir=" + directory,
                        "nuxeo.core.binarymanager_key=repository-test-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var defaults = context.getBean("defaultBlobProvider", BlobProviderConfiguration.class);
                    var uploads = context.getBean("uploadTransientBlobProvider", BlobProviderConfiguration.class);
                    assertThat(defaults.properties()).containsEntry("key", "repository-test-key");
                    assertThat(uploads.factory()).isSameAs(defaults.factory());
                    assertThat(uploads.properties()).doesNotContainKey("key");
                    var blobs = context.getBean(BlobService.class);
                    assertThat(blobs.getBlobProvider("default").getProperties())
                            .containsEntry("key", "repository-test-key");
                    assertThat(blobs.getBlobProvider("uploadTransientBlobProvider").getProperties())
                            .doesNotContainKey("key");
                });
    }

    @Test
    void bindsOriginalMinuteBasedDeploymentProperties(@TempDir Path directory) {
        runner(directory).withPropertyValues("nuxeo.upload.handler.store.ttl=87",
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
        runner(directory).withUserConfiguration(UploadStoreTestConfiguration.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(TransientStoreConfiguration.class)).hasSize(1);
                    assertThat(context.getBean(TransientStoreService.class).getStore("uploadTransientStore"))
                            .isInstanceOf(SimpleTransientStore.class);
                });
    }

    @Test
    void rejectsUnbindableTtlInsteadOfSilentlyUsingTheDefault(@TempDir Path directory) {
        runner(directory).withPropertyValues("nuxeo.upload.handler.store.ttl=invalid")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void uploadHandlerUsesItsSuppliedStore(@TempDir Path directory) throws Exception {
        var stores = mock(TransientStoreService.class);
        var store = mock(TransientStore.class);
        when(stores.getStore("uploadTransientStore")).thenReturn(store);
        var handler = new UploadHandlerConfig().handler(stores, mock(UploadMalwareScanGate.class));
        assertThat(handler).isExactlyInstanceOf(DefaultUploadHandler.class);
        assertThat(handler.getTransientStore()).isSameAs(store);
    }

    private ApplicationContextRunner runner(Path directory) {
        return new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                BlobServiceAutoConfiguration.class, BlobStoreServicesAutoConfiguration.class,
                TransientStoreAutoConfiguration.class, UploadStoreAutoConfiguration.class,
                MalwareScanAutoConfiguration.class))
                .withUserConfiguration(Storage.class)
                .withPropertyValues("nuxeo.binarystores.root=" + directory);
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        BlobProviderConfiguration defaultBlobProvider(BlobStoreServices services,
                @Value("${nuxeo.binarystores.root}") Path directory) {
            return new BlobProviderConfiguration("default", () -> new LocalBlobProvider(services, directory),
                    Map.of("path", "default", "custom-setting", "preserved"));
        }
    }
}
