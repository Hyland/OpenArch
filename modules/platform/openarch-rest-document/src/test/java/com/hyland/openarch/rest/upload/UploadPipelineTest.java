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
import static com.hyland.openarch.rest.upload.config.UploadServiceConfiguration.UPLOAD_DNS_RESOLVER_BEAN;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.http.conn.DnsResolver;
import org.apache.http.impl.conn.SystemDefaultDnsResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.hyland.openarch.autoconfiguration.MalwareScanAutoConfiguration;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.DocumentSecurityException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobProvider;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.BlobStoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.SimpleTransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.RepositoryPrincipalImpl;
import com.hyland.openarch.rest.upload.config.UploadServiceConfiguration;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.handler.UploadHandlerConfig;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

import com.sun.net.httpserver.HttpServer;
import javax.security.auth.login.LoginException;

class UploadPipelineTest {

    private final LoginServiceImpl logins = new LoginServiceImpl(RepositoryPrincipalImpl::new);

    private LoginContext login;

    @BeforeEach
    void authenticate() throws LoginException {
        authenticate("test-owner");
    }

    @AfterEach
    void clearAuthentication() {
        if (login != null) {
            login.close();
            login = null;
        }
    }

    @ParameterizedTest
    @CsvSource({ "key-value-blob,true", "key-value-blob,false", "file,true", "file,false" })
    void concurrentChunksKeepTheLatestSnapshotAndFullPartialSize(String backend, boolean sharedInstance,
            @TempDir Path temporary, @TempDir Path data) {
        runner(backend, temporary, data).run(context -> {
            assertThat(context).hasNotFailed();
            var handler = context.getBean(UploadHandler.class);
            try (var workers = Executors.newFixedThreadPool(5)) {
                for (int attempt = 0; attempt < 20; attempt++) {
                    var upload = handler.newUpload();
                    var ready = new CyclicBarrier(5);
                    var chunks = new ArrayList<Future<?>>();
                    for (int index = 0; index < 5; index++) {
                        int chunkIndex = index;
                        var requestUpload = sharedInstance ? upload : handler.getUpload(upload.getId());
                        chunks.add(workers.submit(() -> {
                            ready.await(10, TimeUnit.SECONDS);
                            requestUpload.addChunk(Blobs.createBlob("chunk-" + chunkIndex), "chunks.txt",
                                    "text/plain", "UTF-8", 5, chunkIndex);
                            return null;
                        }));
                    }
                    for (var chunk : chunks) {
                        chunk.get(10, TimeUnit.SECONDS);
                    }
                    var completed = sharedInstance ? upload : handler.getUpload(upload.getId());
                    assertThat(completed.getChunkIndexes()).containsExactly(0, 1, 2, 3, 4);
                    assertThat(completed.getPartialFileSize()).isEqualTo(35);
                    assertThat(completed.getBlob().getString()).isEqualTo("chunk-0chunk-1chunk-2chunk-3chunk-4");
                    completed.clean();
                }
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "key-value-blob", "file" })
    void streamsBase64AndChunksUseStorageAndDeterministicTemporaryFileOwnership(String backend,
            @TempDir Path temporary, @TempDir Path data) throws Exception {
        runner(backend, temporary, data.resolve("first")).run(first -> {
            assertThat(first).hasNotFailed();
            var service = first.getBean(UploadService.class);
            var handler = first.getBean(UploadHandler.class);
            var plain = service.handleUpload(handler, "text/plain",
                    new UploadDTO(null, "plain.txt", "text/plain", "UTF-8", null, false, null, null),
                    bytes("integration stream"));
            assertThat(plain.getStatusCode().value()).isEqualTo(201);
            assertThat(plain.getBody().getBlob().getString()).isEqualTo("integration stream");
            assertThat(plain.getBody().getStatus()).isEqualTo(UploadStatus.READY);
            var base64 = Base64.getEncoder().encode("integration base64".getBytes(StandardCharsets.UTF_8));
            var encoded = service.processUpload(handler, "text/plain",
                    new UploadDTO(null, "encoded.txt", "text/plain", "UTF-8", "base64", false, null, null),
                    new ByteArrayInputStream(base64));
            assertThat(encoded.getBlob().getString()).isEqualTo("integration base64");
            var beginning = service.handleUpload(handler, "text/plain",
                    new UploadDTO(null, "chunks.txt", "text/plain", "UTF-8", null, true, 2, 0), bytes("first-"));
            assertThat(beginning.getStatusCode().value()).isEqualTo(202);
            var finished = service.handleUpload(handler, "text/plain",
                    new UploadDTO(beginning.getBody().getId(), "chunks.txt", "text/plain", "UTF-8",
                            null, true, 2, 1), bytes("second"));
            assertThat(finished.getStatusCode().value()).isEqualTo(201);
            assertThat(finished.getBody().getBlob().getString()).isEqualTo("first-second");
            assertThat(finished.getBody().getStatus()).isEqualTo(UploadStatus.READY);
            assertThat(finished.getBody().isChunksCompleted()).isTrue();
            assertThat(finished.getBody().getFileName()).isEqualTo("chunks.txt");
            try (var files = Files.list(temporary)) {
                assertThat(files).isEmpty();
            }
            String id = plain.getBody().getId();
            authenticate("another-owner");
            assertThatThrownBy(() -> handler.getUpload(id)).isInstanceOf(DocumentSecurityException.class);
            authenticate("test-owner");
            runner(backend, temporary, data.resolve("second")).run(second -> {
                assertThat(second).hasNotFailed();
                assertThat(second.getBean(UploadHandler.class).getUpload(id)).isNull();
            });
        });
        try (var files = Files.list(temporary)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void rejectedOrFailedInputClosesStreamsAndRemovesOnlyItsRequestTemporaryFile(@TempDir Path temporary,
            @TempDir Path data) throws Exception {
        var closed = new AtomicBoolean();
        runner("key-value-blob", temporary, data).run(context -> {
            var service = context.getBean(UploadService.class);
            var handler = context.getBean(UploadHandler.class);
            var dto = new UploadDTO(null, "failure.txt", "text/plain", null, null, false, null, null);
            InputStream input = new InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("source read failed");
                }

                @Override
                public void close() {
                    closed.set(true);
                }
            };
            assertThatThrownBy(() -> service.processUpload(handler, "text/plain", dto, input))
                    .isInstanceOf(IOException.class).hasMessage("source read failed");
            assertThat(closed.get()).isTrue();
            var invalid = new UploadDTO(null, "invalid.txt", "not a content type", null, null, false, null, null);
            assertThatThrownBy(() -> service.processUpload(handler, "text/plain", invalid, bytes("rejected")))
                    .isInstanceOf(RepositoryException.class).hasMessageContaining("Invalid mimeType");
            try (var files = Files.list(temporary)) {
                assertThat(files).isEmpty();
            }
        });
    }

    @Test
    void uriUploadsUseSpringSchemeHostAndHeaderPolicyAndOwnTheDownloadedTemporaryFile(@TempDir Path temporary,
            @TempDir Path data) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/content", exchange -> {
            byte[] body = "integration external content".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            String uri = "http://127.0.0.1:" + server.getAddress().getPort() + "/content";
            runner("key-value-blob", temporary, data)
                    // UploadDnsResolver rejects loopback (covered by UploadDnsResolverTest); allow the local server
                    .withBean(UPLOAD_DNS_RESOLVER_BEAN, DnsResolver.class, () -> SystemDefaultDnsResolver.INSTANCE)
                    .withPropertyValues(UploadExternalUriClient.UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY + "=true",
                            UploadExternalUriClient.UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY + "=127.0.0.1")
                    .run(context -> {
                        var uploaded = context.getBean(UploadService.class).processUpload(
                                context.getBean(UploadHandler.class), "text/uri-list",
                                new UploadDTO(null, "external.txt", null, null, null, false, null, null), bytes(uri));
                        assertThat(uploaded.getBlob().getString()).isEqualTo("integration external content");
                        assertThat(uploaded.getMimeType()).isEqualTo("text/plain");
                        assertThat(uploaded.getEncoding()).isEqualTo("UTF-8");
                    });
            try (var files = Files.list(temporary)) {
                assertThat(files).isEmpty();
            }
        } finally {
            server.stop(0);
        }
    }

    private static InputStream bytes(String content) {
        return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
    }

    private void authenticate(String name) throws LoginException {
        if (login != null) {
            login.close();
            login = null;
        }
        login = logins.loginUser(name);
    }

    private ApplicationContextRunner runner(String backend, Path temporary, Path data) {
        return new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                BlobServiceAutoConfiguration.class, BlobStoreServicesAutoConfiguration.class,
                TransientStoreAutoConfiguration.class, MalwareScanAutoConfiguration.class))
                .withUserConfiguration(UploadHandlerConfig.class, UploadServiceConfiguration.class, Storage.class)
                .withPropertyValues("test.upload.backend=" + backend,
                        "test.upload.data=" + data);
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean("defaultBlobProvider")
        BlobProviderConfiguration uploadBlobProvider(BlobStoreServices services) {
            return new BlobProviderConfiguration("default", () -> new InMemoryBlobProvider(services),
                    Map.of("transient", "true"));
        }

        @Bean("uploadTransientStoreDefinition")
        TransientStoreConfiguration uploadStore(Environment environment) {
            if ("file".equals(environment.getProperty("test.upload.backend"))) {
                return new TransientStoreConfiguration(new TransientStoreConfig("default"),
                        () -> new SimpleTransientStore(Path.of(environment.getRequiredProperty("test.upload.data"))));
            }
            return new TransientStoreConfiguration(new TransientStoreConfig("uploadTransientStore"));
        }
    }
}
