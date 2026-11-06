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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.binary.BinaryManagerRootDescriptor;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class NativeLocalBlobProviderTest {

    @TempDir
    Path directory;

    @Test
    void persistsBytesAndReopensTheExistingLayoutWithoutRuntimeOrEnvironmentLookup() {
        var key = new AtomicReference<String>();
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            var provider = (LocalBlobProvider) context.getBean(BlobService.class).getBlobProvider("default");
            key.set(provider.writeBlob(new StringBlob("persisted local blob")));
            assertThat(key.get()).isEqualTo(DigestUtils.sha256Hex("persisted local blob"));
            assertThat(read(provider, key.get()).getString()).isEqualTo("persisted local blob");
            assertThat(provider.getStorageDir()).isEqualTo(directory.resolve("binaries/data"));
        });
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            var provider = (LocalBlobProvider) context.getBean(BlobService.class).getBlobProvider("default");
            var blob = read(provider, key.get());
            assertThat(blob.getString()).isEqualTo("persisted local blob");
            assertThat(blob.getFile()).isFile();
            assertThat(provider.writeBlob(blob)).isEqualTo(key.get());
        });
        assertThat(directory.resolve("binaries/config.xml")).isRegularFile();
    }

    @Test
    void honorsThePersistedDirectoryDepthAndKeepsNamespacedProvidersSeparate() throws Exception {
        var base = Files.createDirectories(directory.resolve("binaries"));
        var descriptor = new BinaryManagerRootDescriptor();
        descriptor.digest = "SHA-256";
        descriptor.depth = 3;
        descriptor.write(base.resolve("config.xml").toFile());
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(BlobService.class);
            var provider = (LocalBlobProvider) service.getBlobProvider("default");
            var other = (LocalBlobProvider) service.getBlobProviderWithNamespace("other", "default");
            var key = provider.writeBlob(new StringBlob("layout"));
            var file = read(provider, key).getFile().toPath();
            assertThat(provider.getStorageDir().relativize(file).toString())
                    .isEqualTo(Path.of(key.substring(0, 2), key.substring(2, 4), key.substring(4, 6), key).toString());
            assertThat(other.getStorageDir()).isEqualTo(directory.resolve("binaries_other/data"));
            assertThat(other.writeBlob(read(provider, key))).isEqualTo(key);
            assertThat(read(other, key).getString()).isEqualTo("layout");
        });
    }

    @Test
    void resolvesRelativeAndAbsoluteProviderPathsAgainstTheExplicitDirectory() throws Exception {
        var relative = new LocalBlobStoreConfiguration(Map.of("path", "unused/../relative"), directory);
        assertThat(relative.storageDir).isEqualTo(directory.resolve("relative/data"));
        var absolute = new LocalBlobStoreConfiguration(Map.of("path", directory.resolve("absolute").toString()),
                directory.resolve("not-used"));
        assertThat(absolute.storageDir).isEqualTo(directory.resolve("absolute/data"));
    }

    private static SimpleManagedBlob read(LocalBlobProvider provider, String key) throws Exception {
        var info = new BlobInfo();
        info.setKey(provider.getBlobProviderId() + ":" + key);
        info.setMimeType("text/plain");
        return (SimpleManagedBlob) provider.readBlob(info);
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                        DefaultLocalBlobProviderAutoConfiguration.class, BlobServiceAutoConfiguration.class))
                .withUserConfiguration(Assembly.class)
                .withPropertyValues("native.local.root=" + directory, "nuxeo.binarystores.root=" + directory,
                        "nuxeo.data.dir=" + directory);
    }

    @Configuration(proxyBeanMethods = false)
    static class Assembly {

        @Bean
        BlobStoreServices blobStoreServices(ObjectProvider<BlobService> blobs, KeyValueService keys,
                Environment environment) {
            return new BlobStoreServices(blobs::getObject, (provider, key) -> {
                throw new AssertionError("Unexpected asynchronous digest");
            }, keys, Path.of(environment.getRequiredProperty("native.local.root")));
        }

    }

    @Test
    void preservesDefaultContributionPropertiesAndExplicitlyRejectsUnconvertedBackendSelection() {
        runner().withPropertyValues("nuxeo.core.binarymanager_key=legacy-key").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean("defaultBlobProvider", BlobProviderConfiguration.class).properties())
                    .containsEntry("path", directory.resolve("binaries").toString()).containsEntry("key", "legacy-key");
        });
        runner().withPropertyValues("nuxeo.core.binarymanager=custom.Backend").run(context -> {
            assertThat(context).hasFailed().getFailure().hasRootCauseMessage(
                    "Native default blob provider does not support custom.Backend; supply a defaultBlobProvider "
                            + "BlobProviderConfiguration bean for this backend");
        });
    }

    @Test
    void explicitProviderBeanReplacesTheDefaultWithoutConstructingLocalStorage() {
        var provider = org.mockito.Mockito.mock(BlobProvider.class);
        var custom = new BlobProviderConfiguration("default", () -> provider, Map.of());
        runner().withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> custom)
                .withPropertyValues("nuxeo.core.binarymanager=custom.Backend").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("defaultBlobProvider")).isSameAs(custom);
                    assertThat(context.getBean(BlobService.class).getBlobProvider("default"))
                            .isSameAs(provider);
                    assertThat(directory.resolve("binaries")).doesNotExist();
                });
    }

    @Test
    void nativeLocalProviderIsNotSelectedInLegacyMode() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DefaultLocalBlobProviderAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean("defaultBlobProvider"));
    }
}
