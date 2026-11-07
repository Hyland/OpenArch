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
package com.hyland.openarch.ecm.core.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.kv.KeyValueStore;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class LockHelperOwnershipTest {

    @Test
    void usesTheSuppliedStoreAndPreservesBothImperativeTransactionRestarts() {
        var store = mock(KeyValueStore.class);
        when(store.compareAndSet("doc", null, LockHelper.LOCK)).thenReturn(true);
        try (var transactions = mockStatic(TransactionHelper.class)) {
            assertThat(LockHelper.doAtomically(store, "doc", () -> {
                transactions.verify(TransactionHelper::commitOrRollbackTransaction);
                transactions.verify(TransactionHelper::startTransaction);
                return "result";
            })).isEqualTo("result");
            transactions.verify(TransactionHelper::commitOrRollbackTransaction, times(2));
            transactions.verify(TransactionHelper::startTransaction, times(2));
        }
        verify(store).compareAndSet("doc", null, LockHelper.LOCK);
        verify(store).put("doc", (String) null);
    }

    @Test
    void failedOperationsStillRestartTheTransactionAndUnlockTheirStore() {
        var store = mock(KeyValueStore.class);
        var failure = new IllegalStateException("operation failed");
        when(store.compareAndSet("doc", null, LockHelper.LOCK)).thenReturn(true);
        try (var transactions = mockStatic(TransactionHelper.class)) {
            assertThatThrownBy(() -> LockHelper.doAtomically(store, "doc", () -> {
                throw failure;
            })).isSameAs(failure);
            transactions.verify(TransactionHelper::commitOrRollbackTransaction, times(2));
            transactions.verify(TransactionHelper::startTransaction, times(2));
        }
        verify(store).put("doc", (String) null);
    }

    @Test
    void rejectsMissingOwnersAndOperationsBeforeAcquiringALock() {
        var store = mock(KeyValueStore.class);
        Supplier<Object> missingOperation = null;
        assertThatThrownBy(() -> LockHelper.doAtomically(null, "doc", () -> "result"))
                .isInstanceOf(NullPointerException.class).hasMessage("Lock key/value store is required");
        assertThatThrownBy(() -> LockHelper.doAtomically(store, "doc", missingOperation))
                .isInstanceOf(NullPointerException.class).hasMessage("Atomic operation is required");
        verifyNoInteractions(store);
    }
}
