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

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_VIEWED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.PathRef;
import com.hyland.openarch.ecm.core.api.UpdateCondition;
import com.hyland.openarch.ecm.platform.usermanager.RepositoryPrincipalImpl;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.document.utils.ACLChangesHandler;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.JtaActivator;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import tools.jackson.databind.ObjectMapper;

class NativeDocumentServicesTest {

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
    void realDocumentApiManagersUseContextSessionsPrincipalsAndAuditEventsWithoutRuntimeAcquisition() {
        var users = mock(UserManager.class);
        when(users.getPrincipal("native-actor")).thenReturn(new RepositoryPrincipalImpl("native-actor"));
        var viewed = new ConcurrentLinkedQueue<String>();
        EventListener audit = event -> {
            var context = (DocumentEventContext) event.getContext();
            viewed.add(context.getCoreSession().getRepositoryName() + ":" + context.getSourceDocument().getId()
                    + ":" + context.getPrincipal().getActingId());
        };
        var runner = new ApplicationContextRunner().withUserConfiguration(NativeRepositoryTestConfiguration.class,
                Assembly.class, DocumentMapper.class, DocumentManager.class)
                .withBean(UserManager.class, () -> users)
                .withBean(UploadHandler.class, () -> mock(UploadHandler.class))
                .withBean(UploadService.class, () -> mock(UploadService.class))
                .withBean(ACLMapper.class, () -> mock(ACLMapper.class))
                .withBean(ACLChangesHandler.class, () -> mock(ACLChangesHandler.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(EventListenerDescriptor.class,
                        () -> new EventListenerDescriptor("native-document-view", 0, Set.of(DOCUMENT_VIEWED), audit));
        try (var legacy = mockStatic(Framework.class)) {
            runner.run(context -> {
                assertThat(context).hasNotFailed();
                var manager = context.getBean(DocumentManager.class);
                var id = new AtomicReference<String>();
                try (var login = context.getBean(LoginService.class).loginSystem("native-actor")) {
                    TransactionHelper.runInTransaction(() -> {
                        var input = new DocumentDTO();
                        input.setName("native-api");
                        input.setPrimaryType("SysFolder");
                        input.setTitle("Native");
                        input.setProperties(new HashMap<>());
                        var created = manager.createDocument("native", new PathRef("/"), input, true);
                        assertThat(created.getCreator().id()).isEqualTo("native-actor");
                        assertThat(created.getCreated()).isNotNull();
                        assertThat(created.getRepository()).isEqualTo("native");
                        id.set(created.getId());
                    });
                    var reference = new IdRef(id.get());
                    TransactionHelper.runInTransaction(() -> {
                        var input = new DocumentDTO();
                        input.setTitle("Committed");
                        input.setProperties(new HashMap<>());
                        var changed = manager.updateDocument("native", reference, input,
                                UpdateCondition.hxql("sys_title = 'Native'"), true);
                        assertThat(changed.getTitle()).isEqualTo("Committed");
                        assertThat(changed.getLastContributor().id()).isEqualTo("native-actor");
                    });
                    TransactionHelper.startTransaction();
                    try {
                        var input = new DocumentDTO();
                        input.setTitle("Rolled back");
                        input.setProperties(new HashMap<>());
                        manager.updateDocument("native", reference, input, null, true);
                    } finally {
                        TransactionHelper.setTransactionRollbackOnly();
                        TransactionHelper.commitOrRollbackTransaction();
                    }
                    TransactionHelper.runInTransaction(() -> {
                        var read = manager.getDocument("native", reference, true, false);
                        assertThat(read.getTitle()).isEqualTo("Committed");
                        assertThat(read.getCreator().id()).isEqualTo("native-actor");
                    });
                }
                assertThat(viewed).containsExactly("native:" + id.get() + ":native-actor");
                verify(users, atLeastOnce()).getPrincipal("native-actor");
            });
            legacy.verifyNoInteractions();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Assembly {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("native", "Native document API repository", true, false, factory,
                    new PoolConfiguration());
        }
    }
}
