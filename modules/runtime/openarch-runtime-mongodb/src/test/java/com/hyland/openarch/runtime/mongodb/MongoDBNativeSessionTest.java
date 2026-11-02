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
package com.hyland.openarch.runtime.mongodb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import javax.transaction.xa.XAResource;
import javax.transaction.xa.Xid;

import jakarta.transaction.RollbackException;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.transaction.TransactionRuntimeException;

import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoClient;

@ExtendWith(MockitoExtension.class)
class MongoDBNativeSessionTest {

    @Mock
    TransactionManager manager;

    @Mock
    Transaction transaction;

    @Mock
    MongoClient client;

    @Mock
    ClientSession session;

    @Mock
    Xid xid;

    @Test
    void enlistsAndCleansUpThroughTheInjectedManager() throws Exception {
        MongoDBComponent service = activeService(true);
        assertThat(service.getOrCreateSession()).isSameAs(session);
        when(session.hasActiveTransaction()).thenReturn(true);
        assertThat(service.getOrCreateSession()).isSameAs(session);
        var resource = ArgumentCaptor.forClass(XAResource.class);
        var synchronization = ArgumentCaptor.forClass(Synchronization.class);
        verify(transaction).enlistResource(resource.capture());
        verify(transaction).registerSynchronization(synchronization.capture());
        resource.getValue().commit(xid, true);
        verify(session).commitTransaction();
        when(session.hasActiveTransaction()).thenReturn(false);
        synchronization.getValue().afterCompletion(Status.STATUS_COMMITTED);
        verify(session).close();
        assertThat(service.getCurrentSession()).isNull();
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void rejectsMissingOrRollbackOnlyTransactions() throws Exception {
        var service = new MongoDBComponent(new MongoDBConnectionConfig(), manager);
        assertThatThrownBy(service::getOrCreateSession).isInstanceOf(IllegalStateException.class);
        when(manager.getTransaction()).thenReturn(transaction);
        when(transaction.getStatus()).thenReturn(Status.STATUS_MARKED_ROLLBACK);
        assertThatThrownBy(service::getOrCreateSession).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void closesTheSessionWhenEnlistmentIsRejected() throws Exception {
        MongoDBComponent service = activeService(false);
        assertThatThrownBy(service::getOrCreateSession).isInstanceOf(TransactionRuntimeException.class);
        verify(session).close();
        assertThat(service.getCurrentSession()).isNull();
    }

    @Test
    void marksTheTransactionForRollbackWhenCleanupRegistrationFails() throws Exception {
        MongoDBComponent service = activeService(true);
        doThrow(new RollbackException("registration failure")).when(transaction).registerSynchronization(any());
        assertThatThrownBy(service::getOrCreateSession).isInstanceOf(TransactionRuntimeException.class);
        verify(transaction).setRollbackOnly();
        verify(session).close();
        assertThat(service.getCurrentSession()).isNull();
    }

    private MongoDBComponent activeService(boolean acceptResource) throws Exception {
        when(manager.getTransaction()).thenReturn(transaction);
        when(transaction.getStatus()).thenReturn(Status.STATUS_ACTIVE);
        when(transaction.enlistResource(any())).thenReturn(acceptResource);
        when(client.startSession()).thenReturn(session);
        var service = spy(new MongoDBComponent(new MongoDBConnectionConfig(), manager));
        doReturn(client).when(service).getClient();
        return service;
    }
}
