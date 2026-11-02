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
package com.hyland.openarch.rest.document;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.PathRef;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.impl.ACLImpl;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobProvider;
import com.hyland.openarch.ecm.core.config.BlobStoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.GenericEvent;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.RepositoryPrincipalImpl;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACEMapper;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.document.utils.ACLChangesHandler;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadDTO;
import com.hyland.openarch.rest.upload.UploadHandlerCleaner;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.UploadServiceImpl;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.handler.UploadHandlerConfig;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.JtaActivator;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import tools.jackson.databind.ObjectMapper;

class NativeDocumentUploadIntegrationTest {

    private final JtaActivator facility = new JtaActivator();

    @BeforeEach
    void startExistingImperativeTransactionFacility() {
        assertThat(Framework.isInitialized()).isFalse();
        try (var legacy = mockStatic(Framework.class)) {
            legacy.when(() -> Framework.getProperty(RepositoryContainer.TX_TIMEOUT_PROPERTY,
                    RepositoryContainer.TX_TIMEOUT_PROPERTY_DEFAULT)).thenReturn("300");
            facility.activate();
        }
    }

    @AfterEach
    void stopTransactionFacility() {
        TransactionHelper.commitOrRollbackTransaction();
        facility.deactivate();
    }

    @Test
    void committedAttachmentsRetainDocumentBytesAndReleaseUploadsWhileRollbackLeavesThemRetryable(@TempDir Path temp) {
        var usage = new ConcurrentLinkedQueue<String>();
        EventListener listener = event -> usage.add((String) event.getContext().getProperty(GenericEvent.DATA));
        try (var legacy = mockStatic(Framework.class)) {
            runner(temp).withBean(EventListenerDescriptor.class,
                    () -> new EventListenerDescriptor("native-upload-usage", 0, Set.of("generic-upload"), listener))
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        var handler = context.getBean(UploadHandler.class);
                        var documents = context.getBean(DocumentManager.class);
                        var sessions = context.getBean(CoreSessionAccess.class);
                        try (var login = context.getBean(LoginService.class).loginSystem()) {
                            TransactionHelper.runInTransaction(() -> {
                                var session = sessions.getSession("native");
                                var acl = new ACLImpl();
                                acl.add(ACE.builder().user("native-reader").permission("Read").build());
                                session.getRootDocument().setACL(acl, true);
                                session.save();
                            });
                            var uploaded = upload(context.getBean(UploadService.class), handler, "attached content");
                            var document = new AtomicReference<DocumentDTO>();
                            TransactionHelper.runInTransaction(() -> document.set(documents.createDocument("native",
                                    new PathRef("/"), input("attached", uploaded.getId()), true)));
                            assertThat(document.get().getEffectiveAcl().stream()
                                    .anyMatch(ace -> ace.user() != null && "native-reader".equals(ace.user().id())))
                                    .isTrue();
                            assertThat(handler.getUpload(uploaded.getId()).isReleased()).isTrue();
                            TransactionHelper.runInTransaction(() -> {
                                Blob blob = (Blob) sessions.getSession("native")
                                        .getDocument(new IdRef(document.get().getId())).getPropertyValue(SYSFILE_BLOB);
                                try {
                                    assertThat(blob.getString()).isEqualTo("attached content");
                                } catch (IOException e) {
                                    throw new AssertionError(e);
                                }
                            });
                            assertThat(usage).hasSize(1);
                            var payload = context.getBean(ObjectMapper.class).readTree(usage.element());
                            assertThat(payload.get("length").asLong()).isEqualTo("attached content".length());
                            assertThat(payload.get("mimeType").asString()).isEqualTo("text/plain");
                            var retryable = upload(context.getBean(UploadService.class), handler, "retryable content");
                            TransactionHelper.startTransaction();
                            try {
                                documents.createDocument("native", new PathRef("/"),
                                        input("rolled-back", retryable.getId()), true);
                            } finally {
                                TransactionHelper.setTransactionRollbackOnly();
                                TransactionHelper.commitOrRollbackTransaction();
                            }
                            assertThat(handler.getUpload(retryable.getId()).isReleased()).isFalse();
                            assertThat(handler.getUpload(retryable.getId()).getBlob().getString())
                                    .isEqualTo("retryable content");
                            TransactionHelper.runInTransaction(() -> documents.createDocument("native", new PathRef("/"),
                                    input("retried", retryable.getId()), true));
                            assertThat(handler.getUpload(retryable.getId()).isReleased()).isTrue();
                        }
                    });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void contextsSharingAThreadAndTransactionRegisterIndependentUploadReleaseTracking(@TempDir Path temp) {
        try (var legacy = mockStatic(Framework.class)) {
            runner(temp.resolve("first")).run(first -> runner(temp.resolve("second")).run(second -> {
                assertThat(first).hasNotFailed();
                assertThat(second).hasNotFailed();
                var firstHandler = first.getBean(UploadHandler.class);
                var secondHandler = second.getBean(UploadHandler.class);
                try (var login = first.getBean(LoginService.class).loginSystem()) {
                    var firstUpload = upload(first.getBean(UploadService.class), firstHandler, "first content");
                    var secondUpload = upload(second.getBean(UploadService.class), secondHandler, "second content");
                    TransactionHelper.runInTransaction(() -> {
                        first.getBean(DocumentManager.class).createDocument("native", new PathRef("/"),
                                input("first", firstUpload.getId()), true);
                        second.getBean(DocumentManager.class).createDocument("native", new PathRef("/"),
                                input("second", secondUpload.getId()), true);
                    });
                    assertThat(firstHandler.getUpload(firstUpload.getId()).isReleased()).isTrue();
                    assertThat(secondHandler.getUpload(secondUpload.getId()).isReleased()).isTrue();
                }
            }));
            legacy.verifyNoInteractions();
        }
    }

    private static Upload upload(UploadService service, UploadHandler handler, String content) throws Exception {
        return service.processUpload(handler, "text/plain",
                new UploadDTO(null, "native.txt", "text/plain", "UTF-8", null, false, null, null),
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
    }

    private static DocumentDTO input(String name, String uploadId) {
        var dto = new DocumentDTO();
        dto.setName(name);
        dto.setPrimaryType("SysFile");
        dto.setProperties(new HashMap<>(Map.of(SYSFILE_BLOB, Map.of(DocumentMapper.UPLOAD_ID_MARKER, uploadId))));
        return dto;
    }

    private ApplicationContextRunner runner(Path temp) {
        var users = mock(UserManager.class);
        when(users.getPrincipal(anyString())).thenAnswer(invocation -> new RepositoryPrincipalImpl(invocation.getArgument(0)));
        when(users.getPrincipals(anyList())).thenAnswer(invocation -> {
            List<String> ids = invocation.getArgument(0);
            return ids.stream().map(RepositoryPrincipalImpl::new).toList();
        });
        return new ApplicationContextRunner().withUserConfiguration(NativeRepositoryTestConfiguration.class,
                Storage.class, DocumentMapper.class, DocumentManager.class, ACEMapper.class, ACLMapper.class,
                ACLChangesHandler.class, UploadHandlerConfig.class, UploadHandlerCleaner.class, UploadServiceImpl.class)
                .withConfiguration(AutoConfigurations.of(BlobStoreServicesAutoConfiguration.class,
                        TransientStoreAutoConfiguration.class))
                .withBean(UserManager.class, () -> users)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withPropertyValues("nuxeo.tmp.dir=" + temp);
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        BlobProviderConfiguration transientBlobs(BlobStoreServices services) {
            return new BlobProviderConfiguration("default", () -> new InMemoryBlobProvider(services),
                    Map.of("transient", "true"));
        }

        @Bean
        BlobProviderConfiguration documentBlobs(BlobStoreServices services) {
            return new BlobProviderConfiguration("native", () -> new InMemoryBlobProvider(services), Map.of());
        }

        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("native", "Native document upload repository", true, false, factory,
                    new PoolConfiguration());
        }
    }
}
