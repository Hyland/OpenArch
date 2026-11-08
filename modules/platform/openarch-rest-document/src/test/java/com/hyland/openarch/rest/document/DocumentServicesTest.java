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

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_VIEWED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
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
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.document.utils.ACLChangesHandler;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import tools.jackson.databind.ObjectMapper;

import jakarta.transaction.TransactionManager;

class DocumentServicesTest {

    private TransactionManager previousTransactionManager;

    @BeforeEach
    void captureTransactionManager() {
        previousTransactionManager = RepositoryContainer.getTransactionManager();
        assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
    }

    @AfterEach
    void preserveTransactionManagerOwnership() {
        assertThat(RepositoryContainer.getTransactionManager()).isSameAs(previousTransactionManager);
        assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
    }

    @Test
    void realDocumentApiManagersUseContextSessionsPrincipalsAndAuditEvents() {
        var users = mock(UserManager.class);
        when(users.getPrincipal("test-actor")).thenReturn(new RepositoryPrincipalImpl("test-actor"));
        var viewed = new ConcurrentLinkedQueue<String>();
        EventListener audit = event -> {
            var context = (DocumentEventContext) event.getContext();
            viewed.add(context.getCoreSession().getRepositoryName() + ":" + context.getSourceDocument().getId()
                    + ":" + context.getPrincipal().getActingId());
        };
        var runner = new ApplicationContextRunner().withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                SpringRepositoryTestConfiguration.class,
                Assembly.class, DocumentMapper.class, DocumentManager.class)
                .withBean(UserManager.class, () -> users)
                .withBean(UploadHandler.class, () -> mock(UploadHandler.class))
                .withBean(UploadService.class, () -> mock(UploadService.class))
                .withBean(ACLMapper.class, () -> mock(ACLMapper.class))
                .withBean(ACLChangesHandler.class, () -> mock(ACLChangesHandler.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(EventListenerRegistration.class,
                        () -> new EventListenerRegistration("test-document-view", 0, Set.of(DOCUMENT_VIEWED), audit));
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var manager = context.getBean(DocumentManager.class);
            var id = new AtomicReference<String>();
            try (var login = context.getBean(LoginService.class).loginSystem("test-actor")) {
                TransactionHelper.runInTransaction(() -> {
                    var input = new DocumentDTO();
                    input.setName("integration-api");
                    input.setPrimaryType("SysFolder");
                    input.setTitle("Integration");
                    input.setProperties(new HashMap<>());
                    var created = manager.createDocument("integration", new PathRef("/"), input, true);
                    assertThat(created.getCreator().id()).isEqualTo("test-actor");
                    assertThat(created.getCreated()).isNotNull();
                    assertThat(created.getRepository()).isEqualTo("integration");
                    id.set(created.getId());
                });
                var reference = new IdRef(id.get());
                TransactionHelper.runInTransaction(() -> {
                    var input = new DocumentDTO();
                    input.setTitle("Committed");
                    input.setProperties(new HashMap<>());
                    var changed = manager.updateDocument("integration", reference, input,
                            UpdateCondition.hxql("sys_title = 'Integration'"), true);
                    assertThat(changed.getTitle()).isEqualTo("Committed");
                    assertThat(changed.getLastContributor().id()).isEqualTo("test-actor");
                });
                TransactionHelper.startTransaction();
                try {
                    var input = new DocumentDTO();
                    input.setTitle("Rolled back");
                    input.setProperties(new HashMap<>());
                    manager.updateDocument("integration", reference, input, null, true);
                } finally {
                    TransactionHelper.setTransactionRollbackOnly();
                    TransactionHelper.commitOrRollbackTransaction();
                }
                TransactionHelper.runInTransaction(() -> {
                    var read = manager.getDocument("integration", reference, true, false);
                    assertThat(read.getTitle()).isEqualTo("Committed");
                    assertThat(read.getCreator().id()).isEqualTo("test-actor");
                });
            }
            assertThat(viewed).containsExactly("integration:" + id.get() + ":test-actor");
            verify(users, atLeastOnce()).getPrincipal("test-actor");
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class Assembly {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new DBSRepositoryConfiguration();
                descriptor.name = "integration";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("integration", "Integration document API repository", true, false, factory,
                    new PoolConfiguration());
        }
    }
}
