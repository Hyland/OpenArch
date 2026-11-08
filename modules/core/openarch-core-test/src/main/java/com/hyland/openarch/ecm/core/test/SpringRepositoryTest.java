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
package com.hyland.openarch.ecm.core.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.RECORDS_CLEANER_GROUP;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestContextAnnotationUtils;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.PathRef;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.core.api.security.ACL;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobStoreBlobProvider;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.transientstore.TransientStoreServiceImpl;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreProvider;

/**
 * Reuses the Spring context while removing committed documents and clearing test-owned storage after each test.
 * Root ACLs are restored and repository initializers run again before the next test. Tests requiring fresh beans, or
 * class-scoped repository fixtures, can retain explicit {@link DirtiesContext}.
 */
@SpringJUnitConfig(SpringRepositoryTestConfiguration.class)
public abstract class SpringRepositoryTest {

    public static final String ADMIN_USER = "ff7b0360-3594-416c-b587-2fa4dd0839ce";

    @Autowired
    protected CoreSessionAccess sessions;

    @Autowired
    protected CoreSessionService sessionService;

    @Autowired
    protected RepositoryService repositoryService;

    @Autowired
    protected TaskService tasks;

    @Autowired
    private LoginService logins;

    @Autowired
    private BlobService blobs;

    @Autowired
    private ObjectProvider<DefaultKeyValueService> keyValues;

    @Autowired
    private ObjectProvider<TransientStoreServiceImpl> transientStores;

    protected CoreSession session;

    private LoginContext login;

    private final Map<String, ACL> rootAcls = new HashMap<>();

    @BeforeEach
    void startRepositorySession() throws Exception {
        login = logins.loginUser(ADMIN_USER);
        repositoryService.initRepositories();
        awaitTasks();
        assertTrue(TransactionHelper.startTransaction());
        rootAcls.clear();
        for (String repository : repositoryService.getRepositoryNames()) {
            rootAcls.put(repository, sessions.getSystemSession(repository).getRootDocument().getLocalACL().clone());
        }
        session = sessions.getSession("test");
    }

    @AfterEach
    void finishRepositorySession(TestInfo testInfo) {
        try {
            if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                TransactionHelper.setTransactionRollbackOnly();
                TransactionHelper.commitOrRollbackTransaction();
            }
            awaitTasks();
            DirtiesContext classIsolation = TestContextAnnotationUtils.findMergedAnnotation(getClass(),
                    DirtiesContext.class);
            DirtiesContext methodIsolation = AnnotatedElementUtils.findMergedAnnotation(
                    testInfo.getTestMethod().orElseThrow(), DirtiesContext.class);
            boolean classScoped = classIsolation != null
                    && (classIsolation.classMode() == DirtiesContext.ClassMode.AFTER_CLASS
                            || classIsolation.classMode() == DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD);
            boolean contextClosed = methodIsolation != null
                    && methodIsolation.methodMode() == DirtiesContext.MethodMode.AFTER_METHOD;
            if (!classScoped && !contextClosed) {
                cleanupRepositories();
                cleanupTransientStores();
                cleanupBlobStores();
                cleanupKeyValueStores();
            }
        } finally {
            session = null;
            if (login != null) {
                login.close();
            }
        }
    }

    private void cleanupRepositories() {
        var cleaner = new UserPrincipal(ADMIN_USER, List.of(RECORDS_CLEANER_GROUP), true);
        for (String repository : repositoryService.getRepositoryNames()) {
            CoreSession admin = sessionService.createCoreSession(repository, cleaner);
            TransactionHelper.runInTransaction(() -> {
                admin.removeChildren(new PathRef("/"));
                admin.save();
            });
            awaitTasks();
            TransactionHelper.runInTransaction(() -> {
                String rootId = admin.getRootDocument().getId();
                List<DocumentRef> ids = new ArrayList<>();
                try (var results = admin.queryAndFetch("SELECT sys_id FROM SysContent, SysRelation")) {
                    for (Map<String, Object> result : results) {
                        String id = (String) result.get("sys_id");
                        if (!rootId.equals(id)) {
                            ids.add(new IdRef(id));
                            if (ids.size() == 100) {
                                removeDocuments(admin, ids);
                                ids.clear();
                            }
                        }
                    }
                }
                removeDocuments(admin, ids);
                admin.getRootDocument().setACL(Objects.requireNonNull(rootAcls.get(repository),
                        "Missing initial root ACL for repository " + repository), true);
                admin.save();
            });
            awaitTasks();
            TransactionHelper.runInTransaction(() -> assertEquals(0,
                    admin.query("SELECT * FROM SysContent, SysRelation WHERE sys_id <> '%s'".formatted(
                            admin.getRootDocument().getId())).size(),
                    "Repository cleanup left documents in " + repository));
        }
        repositoryService.resetPool();
    }

    private void removeDocuments(CoreSession admin, List<DocumentRef> ids) {
        for (DocumentRef id : ids) {
            if (admin.exists(id) && admin.canRemoveDocument(id)) {
                admin.removeDocument(id);
            }
        }
        DocumentRef[] remaining = ids.stream().filter(admin::exists).toArray(DocumentRef[]::new);
        if (remaining.length != 0) {
            admin.removeDocuments(remaining);
        }
    }

    private void cleanupTransientStores() {
        transientStores.ifAvailable(service -> service.getStores().forEach((name, provider) -> {
            provider.removeAll();
            assertEquals(0, provider.getStorageSize(), "Transient storage cleanup failed for " + name);
        }));
    }

    private void cleanupBlobStores() {
        blobs.getInitializedBlobProviders().forEach((name, provider) -> {
            if (provider instanceof BlobStoreBlobProvider blobProvider) {
                blobProvider.getStore().clear();
            }
        });
    }

    private void cleanupKeyValueStores() {
        keyValues.ifAvailable(service -> service.getKeyValueStores().values().forEach(KeyValueStoreProvider::clear));
    }

    protected void awaitTasks() {
        try {
            assertTrue(tasks.awaitCompletion(Duration.ofSeconds(30)), "Integration repository tasks did not complete");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException("Interrupted waiting for integration repository tasks", e);
        }
    }

    protected void nextTransaction() {
        if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
            TransactionHelper.commitOrRollbackTransaction();
        }
        awaitTasks();
        assertTrue(TransactionHelper.startTransaction());
    }

    protected CoreSession getCoreSession(String user) {
        return getCoreSession(new UserPrincipal(user, null, false));
    }

    protected CoreSession getCoreSession(RepositoryPrincipal principal) {
        return sessionService.createCoreSession("test", principal);
    }

    protected CoreSession reopenCoreSession() {
        session.save();
        nextTransaction();
        repositoryService.resetPool();
        return createCoreSession();
    }

    protected CoreSession createCoreSession() {
        session = sessions.getSession("test");
        return session;
    }

    protected void releaseCoreSession() {
        if (session != null && TransactionHelper.isTransactionActive()) {
            session.save();
        }
        session = null;
    }
}
