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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

@SpringJUnitConfig(MongoDBTransactionsFeature.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
public abstract class AbstractNativeMongoDBTest {

    @Autowired
    protected CoreSession session;

    @Autowired
    protected MongoDBConnectionService mongoService;

    @Autowired
    private LoginService login;

    private LoginContext loginScope;

    private boolean transactionStarted;

    @BeforeEach
    void startNativeTransaction() {
        assertFalse(Framework.isInitialized());
        assertFalse(TransactionHelper.isTransactionActiveOrMarkedRollback());
        loginScope = login.loginSystem();
        transactionStarted = TransactionHelper.startTransaction();
        assertTrue(transactionStarted);
    }

    @AfterEach
    void completeNativeTransaction() {
        try {
            if (transactionStarted && TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                TransactionHelper.commitOrRollbackTransaction();
            }
        } finally {
            if (loginScope != null) {
                loginScope.close();
            }
        }
        if (transactionStarted) {
            assertFalse(TransactionHelper.isTransactionActiveOrMarkedRollback());
        }
    }
}
