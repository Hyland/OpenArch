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
import static org.mockito.Mockito.mock;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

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
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class InMemoryBlobProviderTest {

    @TempDir
    Path directory;

    @Test
    void writesReadsCopiesAndProtectsKeysWithAndWithoutCaching() throws Exception {
        for (boolean caching : new boolean[] { false, true }) {
            runner().withPropertyValues("test.blob.cache=" + caching).run(context -> {
                assertThat(context).hasNotFailed();
                var service = context.getBean(BlobService.class);
                var provider = service.getBlobProvider("default");
                var key = provider.writeBlob(new StringBlob("integration blob"));
                assertThat(key).isEqualTo(DigestUtils.sha256Hex("integration blob"));
                var blob = read(provider, key);
                assertThat(blob.getString()).isEqualTo("integration blob");
                assertThat(provider.writeBlob(blob)).isEqualTo(key);
                assertThat(blob.withKeyAndDigest(blob.getKey(), key).getString()).isEqualTo("integration blob");
                var protections = context.getBean(KeyValueService.class)
                        .getKeyValueStore(AbstractBlobGarbageCollector.GC_KV_STORE_NAME_PREFIX + "default");
                assertThat(protections.getString("write:" + key)).isNotNull();
                var gc = provider.getBinaryGarbageCollector();
                gc.start(false);
                gc.stop(false);
                assertThat(blob.getString()).isEqualTo("integration blob");
            });
            try (var files = Files.list(directory)) {
                assertThat(files).isEmpty();
            }
        }
    }

    @Test
    void emulatedLocalFilesUseTheReceivingTemporaryDirectory() {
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
    }

    @Test
    void emulatedFilesSurvivePathToFileConversionAndAreDeletedAfterBothAreAbandoned() throws Exception {
        var marker = new AtomicReference<WeakReference<Path>>();
        String file = borrowEmulatedFile(marker);
        // File I/O can retain its last Path in the JDK's thread-local native-buffer cache.
        Files.readString(Files.writeString(directory.resolve("other.txt"), "other"));
        long deadline = System.nanoTime() + 10_000_000_000L;
        while ((!marker.get().refersTo(null) || Files.exists(Path.of(file))) && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat(marker.get().get()).isNull();
        assertThat(Path.of(file)).doesNotExist();
    }

    private String borrowEmulatedFile(AtomicReference<WeakReference<Path>> marker) throws Exception {
        var services = new BlobStoreServices(() -> mock(BlobService.class), (providerId, key) -> {},
                mock(KeyValueService.class), directory);
        var store = new InMemoryBlobStore("emulated", "mem", null, new KeyStrategyDigest("SHA-256"),
                false, true, services) {
            @Override
            public OptionalOrUnknown<Path> getFile(String key) {
                var result = super.getFile(key);
                marker.set(new WeakReference<>(result.get()));
                return result;
            }
        };
        store.map.put("entry", "content".getBytes(StandardCharsets.UTF_8));
        var provider = new InMemoryBlobProvider(services) {
            @Override
            protected BlobStore getBlobStore(String id, Map<String, String> properties) {
                digestConfiguration = new DigestConfiguration(properties);
                return store;
            }
        };
        provider.initialize("emulated", Map.of());
        var info = new BlobInfo();
        info.setKey("entry");
        var blob = new SimpleManagedBlob(provider, info);
        return retainConvertedFile(blob, marker);
    }

    private static String retainConvertedFile(SimpleManagedBlob blob,
            AtomicReference<WeakReference<Path>> marker) throws Exception {
        var file = blob.getFile();
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat(marker.get().get()).isNotNull().isSameAs(file.toPath());
        assertThat(file).exists();
        assertThat(Files.readString(file.toPath())).isEqualTo("content");
        String result = file.toString();
        Reference.reachabilityFence(file);
        return result;
    }

    @Test
    void serializedBlobsRequireAnExplicitReceivingContextInsteadOfGlobalLookup() throws Exception {
        runner().run(context -> {
            var provider = context.getBean(BlobService.class).getBlobProvider("default");
            var stored = read(provider, provider.writeBlob(new StringBlob("serialized")));
            var info = new BlobInfo();
            info.setKey(stored.getKey());
            info.setMimeType(stored.getMimeType());
            info.setLength(stored.getLength());
            var blob = new SimpleManagedBlob("default", info);
            var bytes = new ByteArrayOutputStream();
            try (var output = new ObjectOutputStream(bytes)) {
                output.writeObject(blob);
            }
            SimpleManagedBlob detached;
            try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                detached = (SimpleManagedBlob) input.readObject();
            }
            assertThat(context.getBean(BlobService.class).getBlobProvider(detached)).isSameAs(provider);
            assertThatThrownBy(detached::getStream).isInstanceOf(RepositoryException.class)
                    .hasMessage("Managed blob requires a provider context");
            assertThatThrownBy(detached::getFile).isInstanceOf(RepositoryException.class);
            var rebound = new SimpleManagedBlob(provider, info);
            assertThat(rebound.getString()).isEqualTo("serialized");
            assertThat(rebound.getKey()).isEqualTo(detached.getKey());
            assertThat(rebound.getLength()).isEqualTo(detached.getLength());
            assertThat(rebound.withKeyAndDigest(rebound.getKey(), rebound.getDigest()).getString())
                    .isEqualTo("serialized");
        });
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
                .withPropertyValues("test.blob.tmp=" + directory);
    }

    @Configuration(proxyBeanMethods = false)
    static class Assembly {

        @Bean
        BlobStoreServices blobStoreServices(ObjectProvider<BlobService> blobs, KeyValueService keyValues,
                Environment environment) {
            return new BlobStoreServices(blobs::getObject, (provider, key) -> {
                throw new AssertionError("Unexpected asynchronous digest");
            }, keyValues, Path.of(environment.getRequiredProperty("test.blob.tmp")));
        }

        @Bean
        BlobProviderConfiguration blobProvider(BlobStoreServices services, Environment environment) {
            return new BlobProviderConfiguration("default", () -> new InMemoryBlobProvider(services),
                    Map.of("test-caching", environment.getProperty("test.blob.cache", "false")));
        }
    }
}
