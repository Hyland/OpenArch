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
package com.hyland.openarch.ecm.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

/**
 * Tests {@link TransactionHelper#runOutsideTransaction}. Each test starts its own transaction, if any.
 */
@SpringJUnitConfig(TestTransactionHelperRunOutsideTransaction.Transactions.class)
class TestTransactionHelperRunOutsideTransaction {

    @TestConfiguration(proxyBeanMethods = false)
    @ImportAutoConfiguration(ImperativeTransactionAutoConfiguration.class)
    static class Transactions {
    }

    protected final AtomicInteger runs = new AtomicInteger();

    @AfterEach
    void tearDown() {
        if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
            TransactionHelper.setTransactionRollbackOnly();
            TransactionHelper.commitOrRollbackTransaction();
        }
    }

    protected void runOutside() {
        assertFalse(TransactionHelper.isTransactionActiveOrMarkedRollback());
        runs.incrementAndGet();
    }

    @Test
    void testRunsOutsideTransactionThenStartsANewOne() {
        TransactionHelper.startTransaction();

        TransactionHelper.runOutsideTransaction(this::runOutside);

        assertEquals(1, runs.get());
        assertTrue(TransactionHelper.isTransactionActive());
    }

    @Test
    void testCommitsTheCurrentTransactionFirst() {
        TransactionHelper.startTransaction();
        List<String> events = new ArrayList<>();
        TransactionHelper.registerSynchronization(new Synchronization() {
            @Override
            public void beforeCompletion() {
                // nothing to do
            }

            @Override
            public void afterCompletion(int status) {
                events.add(status == Status.STATUS_COMMITTED ? "committed" : "rolled back");
            }
        });

        TransactionHelper.runOutsideTransaction(() -> {
            events.add("run");
        });

        assertEquals(List.of("committed", "run"), events);
    }

    @Test
    void testReturnsTheSupplierResult() {
        TransactionHelper.startTransaction();

        String result = TransactionHelper.runOutsideTransaction(() -> {
            runOutside();
            return "result";
        });

        assertEquals("result", result);
        assertTrue(TransactionHelper.isTransactionActive());
    }

    @Test
    void testFailureMarksTheNewTransactionRollbackOnly() {
        TransactionHelper.startTransaction();

        assertThrows(IllegalStateException.class, () -> TransactionHelper.runOutsideTransaction(() -> {
            throw new IllegalStateException("failed");
        }));

        assertTrue(TransactionHelper.isTransactionMarkedRollback());
    }

    @Test
    void testRollbackOnlyIsKept() {
        TransactionHelper.startTransaction();
        TransactionHelper.setTransactionRollbackOnly();

        TransactionHelper.runOutsideTransaction(this::runOutside);

        assertEquals(1, runs.get());
        assertTrue(TransactionHelper.isTransactionMarkedRollback());
    }

    @Test
    void testWithoutTransaction() {
        TransactionHelper.runOutsideTransaction(this::runOutside);

        assertEquals(1, runs.get());
        assertFalse(TransactionHelper.isTransactionActiveOrMarkedRollback());
    }

}
