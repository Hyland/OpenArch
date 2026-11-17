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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;

import javax.transaction.xa.XAException;
import javax.transaction.xa.XAResource;
import javax.transaction.xa.Xid;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.springframework.test.annotation.DirtiesContext;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.runtime.transaction.TransactionRuntimeException;

import io.dropwizard.metrics5.MetricRegistry;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;

class SpringRepositoryTestLifecycleTest {

    private final Harness harness = new Harness();

    private ImperativeTransactionFacility facility;

    private TestInfo testInfo;

    private Synchronization completion;

    @BeforeEach
    void start(TestInfo testInfo) throws Exception {
        this.testInfo = testInfo;
        harness.session = mock(CoreSession.class);
        harness.tasks = mock(TaskService.class);
        when(harness.tasks.awaitCompletion(any(Duration.class))).thenReturn(true);
        facility = ImperativeTransactionFacility.open(300, new MetricRegistry());
        assertThat(TransactionHelper.startTransaction()).isTrue();
        completion = mock(Synchronization.class);
        TransactionHelper.registerSynchronization(completion);
    }

    @AfterEach
    void close() {
        try {
            if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                TransactionHelper.setTransactionRollbackOnly();
                TransactionHelper.commitOrRollbackTransaction();
            }
        } finally {
            facility.close();
        }
    }

    @Test
    void teardownSavesAndCommitsBeforeAwaitingTasks() throws Exception {
        CoreSession session = harness.session;
        harness.finishRepositorySession(testInfo);

        var order = inOrder(session, completion, harness.tasks);
        order.verify(session).save();
        order.verify(completion).afterCompletion(Status.STATUS_COMMITTED);
        order.verify(harness.tasks).awaitCompletion(Duration.ofSeconds(30));
        assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
    }

    @Test
    void teardownRespectsAnExplicitRollback() throws Exception {
        CoreSession session = harness.session;
        TransactionHelper.setTransactionRollbackOnly();
        harness.finishRepositorySession(testInfo);

        verify(session, never()).save();
        var order = inOrder(completion, harness.tasks);
        order.verify(completion).afterCompletion(Status.STATUS_ROLLEDBACK);
        order.verify(harness.tasks).awaitCompletion(Duration.ofSeconds(30));
    }

    @Test
    void teardownReportsSaveFailuresAndRollsBackBeforeAwaitingTasks() throws Exception {
        var failure = new IllegalStateException("save failed");
        doThrow(failure).when(harness.session).save();

        assertThatThrownBy(() -> harness.finishRepositorySession(testInfo)).isSameAs(failure);

        var order = inOrder(completion, harness.tasks);
        order.verify(completion).afterCompletion(Status.STATUS_ROLLEDBACK);
        order.verify(harness.tasks).awaitCompletion(Duration.ofSeconds(30));
        assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
    }

    @Test
    void teardownReportsCommitFailures() throws Exception {
        var resource = mock(XAResource.class);
        doThrow(new XAException(XAException.XA_RBROLLBACK)).when(resource).commit(any(Xid.class), eq(true));
        assertThat(facility.transactionManager().getTransaction().enlistResource(resource)).isTrue();

        assertThatThrownBy(() -> harness.finishRepositorySession(testInfo))
                .isInstanceOf(TransactionRuntimeException.class);

        verify(completion).afterCompletion(Status.STATUS_ROLLEDBACK);
        verify(harness.tasks).awaitCompletion(Duration.ofSeconds(30));
        assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
    }

    @DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
    static class Harness extends SpringRepositoryTest {
    }
}
