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
package com.hyland.openarch.rest.download;

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import com.hyland.openarch.ecm.core.api.event.CoreEventConstants;
import com.hyland.openarch.ecm.core.event.Event;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.sun.net.httpserver.HttpServer;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.config.CoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class DownloadPipelineTest {

    private ApplicationContextRunner runner(Path directory) {
        return new ApplicationContextRunner().withUserConfiguration(Storage.class)
                .withConfiguration(AutoConfigurations.of(CoreServicesAutoConfiguration.class,
                        DefaultLocalBlobProviderAutoConfiguration.class))
                .withPropertyValues("nuxeo.binarystores.root=" + directory);
    }

    @Test
    void realDocumentDownloadsRetainRangeHeadConditionalDispositionAndUsageBehavior(@TempDir Path directory) {
        var events = new ConcurrentLinkedQueue<String>();
        var capture = new EventListenerRegistration("integration-download-events", 0, Set.of("download", "generic-download"),
                event -> events.add(event.getName()));
        runner(directory).withBean(EventListenerRegistration.class, () -> capture).run(context -> {
            assertThat(context).hasNotFailed();
            try (var login = context.getBean(LoginService.class).loginSystem()) {
                String id = createDocument(context.getBean(CoreSessionAccess.class), "integration download");
                var get = new MockHttpServletRequest("GET", "/api/download");
                var manager = manager(context.getBean(CoreSessionAccess.class), context.getBean(BlobService.class),
                        context.getBean(EventService.class), context.getBean(TypeService.class), get);
                var parsed = manager.resolveXPathAndFilename("/sysfile_blob/upload.txt", "default");
                assertThat(parsed.xpath()).isEqualTo(SYSFILE_BLOB);
                assertThat(parsed.filename()).isEqualTo("upload.txt");
                TransactionHelper.runInTransaction(() -> assertDoesNotThrow(() -> {
                    var response = manager.download("default", id, SYSFILE_BLOB, null, true);
                    assertThat(response.getStatusCode().value()).isEqualTo(200);
                    assertThat(response.getHeaders().getFirst("Content-Disposition")).contains("inline");
                    var output = new ByteArrayOutputStream();
                    response.getBody().writeTo(output);
                    assertThat(output.toString(StandardCharsets.UTF_8)).isEqualTo("integration download");
                    var ranged = new MockHttpServletRequest("GET", "/api/download");
                    ranged.addHeader("Range", "bytes=1-4");
                    var range = manager(context.getBean(CoreSessionAccess.class), context.getBean(BlobService.class),
                            context.getBean(EventService.class), context.getBean(TypeService.class), ranged)
                                    .download("default", id, SYSFILE_BLOB, null, false);
                    assertThat(range.getStatusCode().value()).isEqualTo(206);
                    assertThat(range.getHeaders().getFirst("Content-Range")).isEqualTo("bytes 1-4/20");
                    var bytes = new ByteArrayOutputStream();
                    range.getBody().writeTo(bytes);
                    assertThat(bytes.toString(StandardCharsets.UTF_8)).isEqualTo("nteg");
                    var conditional = new MockHttpServletRequest("GET", "/api/download");
                    conditional.addHeader("If-None-Match", response.getHeaders().getETag());
                    var cached = manager(context.getBean(CoreSessionAccess.class), context.getBean(BlobService.class),
                            context.getBean(EventService.class), context.getBean(TypeService.class), conditional)
                                    .download("default", id, SYSFILE_BLOB, null, true);
                    assertThat(cached.getStatusCode().value()).isEqualTo(304);
                    assertThat(cached.getBody()).isNull();
                    var head = manager(context.getBean(CoreSessionAccess.class), context.getBean(BlobService.class),
                            context.getBean(EventService.class), context.getBean(TypeService.class),
                            new MockHttpServletRequest("HEAD", "/api/download"))
                                    .download("default", id, SYSFILE_BLOB, null, false);
                    assertThat(head.getStatusCode().value()).isEqualTo(204);
                    assertThat(head.getBody()).isNull();
                }));
                assertThat(events).containsExactly("download", "generic-download");
            }
        });
    }

    @Test
    void proxiedDownloadsTransferFileOwnershipToAsyncStreamingAndCleanAbandonedRequests(@TempDir Path directory)
            throws Exception {
        byte[] bytes = "integration download".getBytes(StandardCharsets.UTF_8);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/blob", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/blob");
        try {
            runner(directory).run(context -> {
                assertThat(context).hasNotFailed();
                var blobs = spy(context.getBean(BlobService.class));
                doReturn(uri).when(blobs).getURI(any(), eq(BlobService.UsageHint.DOWNLOAD), eq(-1L), isNull());
                try (var login = context.getBean(LoginService.class).loginSystem()) {
                    String id = createDocument(context.getBean(CoreSessionAccess.class), "integration download");
                    TransactionHelper.runInTransaction(() -> assertDoesNotThrow(() -> {
                        var request = new MockHttpServletRequest("GET", "/api/download");
                        request.setAsyncSupported(true);
                        var manager = manager(context.getBean(CoreSessionAccess.class), blobs,
                                context.getBean(EventService.class), context.getBean(TypeService.class), request);
                        var response = manager.download("default", id, SYSFILE_BLOB, null, false);
                        Path temporary = ownedTemporaryFile(response.getBody());
                        assertThat(temporary.getParent()).isEqualTo(Path.of(System.getProperty("java.io.tmpdir")));
                        assertThat(temporary).exists();
                        var async = request.startAsync(request, new MockHttpServletResponse());
                        manager.closeTemporaryDownloads();
                        var output = new ByteArrayOutputStream();
                        response.getBody().writeTo(output);
                        assertThat(output.toByteArray()).isEqualTo(bytes);
                        async.complete();
                        assertThat(temporary).doesNotExist();
                        var abandoned = new MockHttpServletRequest("GET", "/api/download");
                        abandoned.setAsyncSupported(true);
                        var other = manager(context.getBean(CoreSessionAccess.class), blobs,
                                context.getBean(EventService.class), context.getBean(TypeService.class), abandoned);
                        var abandonedResponse = other.download("default", id, SYSFILE_BLOB, null, false);
                        Path abandonedTemporary = ownedTemporaryFile(abandonedResponse.getBody());
                        assertThat(abandonedTemporary).exists();
                        var completion = abandoned.startAsync(abandoned, new MockHttpServletResponse());
                        other.closeTemporaryDownloads();
                        completion.complete();
                        assertThat(abandonedTemporary).doesNotExist();
                    }));
                }
            });
        } finally {
            server.stop(0);
        }
    }

    private static DownloadManager manager(CoreSessionAccess sessions, BlobService blobs, EventService events,
            TypeService types, MockHttpServletRequest request) {
        var factory = new StaticListableBeanFactory(Map.of("sessions", sessions, "blobs", blobs, "events", events, "types", types));
        return new DownloadManager(request, factory.getBeanProvider(CoreSessionAccess.class),
                factory.getBeanProvider(BlobService.class), factory.getBeanProvider(EventService.class),
                factory.getBeanProvider(TypeService.class));
    }

    private static Path ownedTemporaryFile(StreamingResponseBody body) {
        return (Path) ReflectionTestUtils.getField(body, "ownedTemporaryFile");
    }

    @Test
    void presignedUrlsRetainExpirySafeDispositionAndScopedAuditUsageEvents(@TempDir Path directory) {
        URI uri = URI.create("https://storage.example.test/integration");
        var received = new ConcurrentLinkedQueue<Event>();
        var capture = new EventListenerRegistration("integration-presign-events", 0, Set.of("download", "generic-download"),
                received::add);
        runner(directory).withBean(EventListenerRegistration.class, () -> capture).run(context -> {
            assertThat(context).hasNotFailed();
            var blobs = spy(context.getBean(BlobService.class));
            doReturn(uri).when(blobs).getURI(any(), eq(BlobService.UsageHint.DOWNLOAD), eq(60L), eq(false), isNull());
            try (var login = context.getBean(LoginService.class).loginSystem()) {
                String id = createDocument(context.getBean(CoreSessionAccess.class), "integration HTML", "text/html");
                TransactionHelper.runInTransaction(() -> assertDoesNotThrow(() -> {
                    var response = manager(context.getBean(CoreSessionAccess.class), blobs,
                            context.getBean(EventService.class), context.getBean(TypeService.class),
                            new MockHttpServletRequest("GET", "/api/download/url"))
                                    .generatePresignedUrl("default", id, SYSFILE_BLOB, null, 60L, true);
                    assertThat(response.getBody()).isEqualTo(uri.toString());
                    verify(blobs).getURI(any(), eq(BlobService.UsageHint.DOWNLOAD), eq(60L), eq(false), isNull());
                }));
                assertThat(received).hasSize(2);
                assertThat(received.peek().getContext().getProperty(
                        CoreEventConstants.IS_PRESIGNED_URL)).isEqualTo(true);
            }
        });
    }

    private static String createDocument(CoreSessionAccess sessions, String content) {
        return createDocument(sessions, content, "text/plain");
    }

    private static String createDocument(CoreSessionAccess sessions, String content, String mimeType) {
        var id = new AtomicReference<String>();
        TransactionHelper.runInTransaction(() -> {
            var session = sessions.getSession("default");
            var document = session.createDocumentModel("/", "document-" + UUID.randomUUID(), "SysFile");
            document.create();
            document.setPropertyValue(SYSFILE_BLOB, new StringBlob(content, mimeType, "UTF-8", "upload.txt"));
            session.save();
            id.set(document.getId());
        });
        return id.get();
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        PrincipalFactory principalFactory() {
            return name -> {
                throw new LoginException("Only system login is enabled in this fixture");
            };
        }

        @Bean
        LoginServiceImpl loginService(PrincipalFactory principals) {
            return new LoginServiceImpl(principals);
        }

        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new DBSRepositoryConfiguration();
                descriptor.name = "default";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("default", "Integration download repository", true, false, factory, new PoolConfiguration());
        }
    }
}
