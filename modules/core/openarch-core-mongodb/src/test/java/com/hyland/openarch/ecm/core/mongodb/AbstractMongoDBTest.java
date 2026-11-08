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
package com.hyland.openarch.ecm.core.mongodb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreProvider;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

@SpringJUnitConfig(MongoDBTransactionsTestConfiguration.class)
public abstract class AbstractMongoDBTest {

    @Autowired
    protected CoreSession session;

    @Autowired
    protected MongoDBConnectionService mongoService;

    @Autowired
    private LoginService login;

    @Autowired
    private RepositoryService repositories;

    @Autowired
    private DefaultKeyValueService keyValues;

    private LoginContext loginScope;

    private boolean transactionStarted;

    @BeforeEach
    void startTransaction() {
        assertFalse(TransactionHelper.isTransactionActiveOrMarkedRollback());
        loginScope = login.loginSystem();
        transactionStarted = TransactionHelper.startTransaction();
        assertTrue(transactionStarted);
    }

    @AfterEach
    void completeTransaction() {
        try {
            if (transactionStarted && TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                TransactionHelper.commitOrRollbackTransaction();
            }
            TransactionHelper.runInTransaction(() -> {
                cleanupDocuments();
                cleanupKeyValueStores();
            });
            repositories.resetPool();
        } finally {
            if (loginScope != null) {
                loginScope.close();
            }
        }
        if (transactionStarted) {
            assertFalse(TransactionHelper.isTransactionActiveOrMarkedRollback());
        }
    }

    private void cleanupKeyValueStores() {
        keyValues.getKeyValueStores().values().forEach(KeyValueStoreProvider::clear);
    }

    private void cleanupDocuments() {
        String rootId = session.getRootDocument().getId();
        List<DocumentRef> documents = new ArrayList<>();
        try (var results = session.queryAndFetch("SELECT sys_id FROM SysContent")) {
            for (var row : results) {
                String id = (String) row.get("sys_id");
                if (!rootId.equals(id)) {
                    documents.add(new IdRef(id));
                }
            }
        }
        if (!documents.isEmpty()) {
            session.removeDocuments(documents.toArray(DocumentRef[]::new));
        }
        session.save();
        assertEquals(0, session.query("SELECT * FROM SysContent WHERE sys_id <> '%s'"
                .formatted(rootId)).size(), "MongoDB fixture cleanup left documents");
    }
}
