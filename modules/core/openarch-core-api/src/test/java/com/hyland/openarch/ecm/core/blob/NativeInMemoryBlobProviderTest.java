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
import static org.mockito.Mockito.mockStatic;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.DocumentConstants;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class NativeInMemoryBlobProviderTest {

    @TempDir
    Path directory;

    @Test
    void writesReadsCopiesAndProtectsKeysWithAndWithoutCaching() throws Exception {
        try (var legacy = mockStatic(Framework.class)) {
            for (boolean caching : new boolean[] { false, true }) {
                runner().withPropertyValues("native.blob.cache=" + caching).run(context -> {
                    assertThat(context).hasNotFailed();
                    var service = context.getBean(BlobService.class);
                    var provider = service.getBlobProvider("default");
                    var key = provider.writeBlob(new StringBlob("native blob"));
                    assertThat(key).isEqualTo(DigestUtils.sha256Hex("native blob"));
                    var blob = read(provider, key);
                    assertThat(blob.getString()).isEqualTo("native blob");
                    assertThat(provider.writeBlob(blob)).isEqualTo(key);
                    assertThat(blob.withKeyAndDigest(blob.getKey(), key).getString()).isEqualTo("native blob");
                    var protections = context.getBean(KeyValueService.class)
                            .getKeyValueStore(AbstractBlobGarbageCollector.GC_KV_STORE_NAME_PREFIX + "default");
                    assertThat(protections.getString("write:" + key)).isNotNull();
                    var gc = provider.getBinaryGarbageCollector();
                    gc.start(false);
                    gc.stop(false);
                    assertThat(blob.getString()).isEqualTo("native blob");
                });
                try (var files = Files.list(directory)) {
                    assertThat(files).isEmpty();
                }
            }
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void equalProviderNamesInDifferentContextsStillCopyFromTheOriginatingProvider() {
        try (var legacy = mockStatic(Framework.class)) {
            runner().run(first -> runner().run(second -> {
                assertThat(first).hasNotFailed();
                assertThat(second).hasNotFailed();
                var source = first.getBean(BlobService.class).getBlobProvider("default");
                var destinationService = second.getBean(BlobService.class);
                var destination = destinationService.getBlobProvider("default");
                String key = source.writeBlob(new StringBlob("origin"));
                String otherKey = source.writeBlob(new StringBlob("other origin blob"));
                destinationService.setBlobKeyReplacement("default", key, otherKey);
                var blob = read(source, key);
                assertThat(blob.getString()).isEqualTo("origin");
                assertThat(destinationService.getBlobProvider(blob)).isSameAs(source);
                assertThat(destination).isNotSameAs(source);
                assertThat(destination.writeBlob(blob)).isEqualTo(key);
                assertThat(read(destination, key).getString()).isEqualTo("origin");
            }));
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void emulatedLocalFilesUseTheReceivingTemporaryDirectoryWithoutRuntimeTracking() {
        try (var legacy = mockStatic(Framework.class)) {
            runner().run(context -> {
                var store = new InMemoryBlobStore("emulated", "mem", null, new KeyStrategyDigest("SHA-256"),
                        true, true, context.getBean(BlobStoreServices.class));
                String key = store.writeBlob(
                        new BlobContext(new StringBlob("local file"), "entry", DocumentConstants.SYSFILE_BLOB));
                Path file = store.getFile(key).get();
                try {
                    assertThat(file.getParent()).isEqualTo(directory);
                    assertThat(file).isRegularFile();
                    assertThat(Files.readString(file)).isEqualTo("local file");
                } finally {
                    Files.deleteIfExists(file);
                    store.clear();
                }
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void serializedNativeBlobsRequireAnExplicitReceivingContextInsteadOfGlobalLookup() throws Exception {
        try (var legacy = mockStatic(Framework.class)) {
            runner().run(context -> {
                var provider = context.getBean(BlobService.class).getBlobProvider("default");
                var blob = read(provider, provider.writeBlob(new StringBlob("serialized")));
                var bytes = new ByteArrayOutputStream();
                try (var output = new ObjectOutputStream(bytes)) {
                    output.writeObject(blob);
                }
                SimpleManagedBlob detached;
                try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                    detached = (SimpleManagedBlob) input.readObject();
                }
                assertThatThrownBy(detached::getStream).isInstanceOf(RepositoryException.class)
                        .hasMessage("Native managed blob requires a receiving provider context");
                assertThatThrownBy(detached::getFile).isInstanceOf(RepositoryException.class);
            });
            legacy.verifyNoInteractions();
        }
    }

    private static SimpleManagedBlob read(BlobProvider provider, String key) throws Exception {
        var info = new BlobInfo();
        info.setKey("default:" + key);
        info.setMimeType("text/plain");
        return (SimpleManagedBlob) provider.readBlob(info);
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                        BlobServiceAutoConfiguration.class))
                .withUserConfiguration(Assembly.class)
                .withPropertyValues("native.blob.tmp=" + directory);
    }

    @Configuration(proxyBeanMethods = false)
    static class Assembly {

        @Bean
        BlobStoreServices blobStoreServices(ObjectProvider<BlobService> blobs, KeyValueService keyValues,
                Environment environment) {
            return new BlobStoreServices(blobs::getObject, (provider, key) -> {
                throw new AssertionError("Unexpected asynchronous digest");
            }, keyValues, Path.of(environment.getRequiredProperty("native.blob.tmp")));
        }

        @Bean
        BlobProviderConfiguration blobProvider(BlobStoreServices services, Environment environment) {
            return new BlobProviderConfiguration("default", () -> new InMemoryBlobProvider(services),
                    Map.of("test-caching", environment.getProperty("native.blob.cache", "false")));
        }
    }
}
