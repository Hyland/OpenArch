/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.event.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ContextConsumer;

import com.hyland.openarch.ecm.core.api.ConcurrentUpdateException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.EventContextImpl;
import com.hyland.openarch.ecm.core.event.impl.EventImpl;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

public class TestEventServiceComponent {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(NativeEventTestConfiguration.class)
            .withPropertyValues("com.hyland.openarch.ecm.core.event.tx.post-commit-executor.timeout-ms=100",
                    "com.hyland.openarch.ecm.core.event.tx.bulk-executor.timeout=1");

    private void check(String mode, ContextConsumer<AssertableApplicationContext> assertions) {
        try (var legacy = mockStatic(Framework.class)) {
            runner.withPropertyValues("test.listener.mode=" + mode).run(context -> {
                assertThat(context).hasNotFailed();
                assertTrue(TransactionHelper.startTransaction());
                try {
                    assertions.accept(context);
                } finally {
                    context.getBean(DummyPostCommitEventListener.class).releaseProcessing();
                    if (TransactionHelper.isTransactionActiveOrMarkedRollback()) {
                        TransactionHelper.commitOrRollbackTransaction();
                    }
                }
            });
            legacy.verifyNoInteractions();
        }
    }

    private static void nextTransaction() {
        TransactionHelper.commitOrRollbackTransaction();
        assertTrue(TransactionHelper.startTransaction());
    }

    @Test
    public void testAsync() {
        check("async", context -> {
            var service = context.getBean(EventService.class);
            var probe = context.getBean(DummyPostCommitEventListener.class);
            service.fireEvent(new EventImpl("testasync", new EventContextImpl()));
            assertEquals(0, probe.handledCount());
            var commit = new EventImpl("testnotmached", new EventContextImpl());
            commit.setIsCommitEvent(true);
            service.fireEvent(commit);
            nextTransaction();
            assertTrue(probe.awaitCompleted(1));
            assertEquals(1, probe.handledCount());
            assertEquals(1, probe.eventCount());
            assertEquals("bar", probe.properties.get("foo"));
        });
    }

    @Test
    public void testSyncPostCommitError() {
        checkPostCommit(false, true, false, 2, 4);
    }

    @Test
    public void testSyncPostCommitTimeout() {
        checkPostCommit(false, false, true, 1, 2);
    }

    @Test
    public void testSyncPostCommitBulk() {
        checkPostCommit(true, false, false, 2, 4);
    }

    @Test
    public void testSyncPostCommitErrorBulk() {
        checkPostCommit(true, true, false, 1, 2);
    }

    @Test
    public void testSyncPostCommitTimeoutBulk() {
        checkPostCommit(true, false, true, 1, 2);
    }

    private void checkPostCommit(boolean bulk, boolean error, boolean block, int expectedHandled, int expectedEvents) {
        check("postcommit", context -> {
            var service = context.getBean(EventService.class);
            var probe = context.getBean(DummyPostCommitEventListener.class);
            service.setBulkModeEnabled(bulk);
            service.fireEvent(new EventImpl("testnotmached", new EventContextImpl()));
            var properties = new EventContextImpl();
            if (error) {
                properties.setProperty("throw", true);
            }
            if (block) {
                properties.setProperty("block", true);
            }
            service.fireEvent(new EventImpl("testsyncpostcommit", properties));
            service.fireEvent(new EventImpl("testsyncpostcommit", new EventContextImpl()));
            var commit = new EventImpl("testnotmached", new EventContextImpl());
            commit.setIsCommitEvent(true);
            assertEquals(0, probe.handledCount());
            service.fireEvent(commit);
            nextTransaction();
            if (block) {
                assertTrue(probe.awaitStarted());
            } else {
                assertTrue(probe.awaitCompleted(expectedHandled));
            }
            assertEquals(expectedHandled, probe.handledCount());
            assertEquals(expectedEvents, probe.eventCount());
            if (block && !bulk) {
                probe.releaseProcessing();
                assertTrue(probe.awaitCompleted(2));
                assertEquals(2, probe.handledCount());
                assertEquals(4, probe.eventCount());
            } else if (block) {
                assertTrue(probe.awaitCompleted(expectedHandled));
                assertEquals(1, probe.interruptCount());
                assertEquals(1, probe.handledCount());
            }
        });
    }

    @Test
    public void testConcurrentUpdateExceptionNotSwallowed() {
        check("async", context -> {
            var event = new EventImpl("testasync", new EventContextImpl());
            event.getContext().setProperty("throw-concurrent", "yes");
            var exception = assertThrows(ConcurrentUpdateException.class,
                    () -> context.getBean(EventService.class).fireEvent(event));
            assertEquals("too fast bro", exception.getMessage());
        });
    }

    @Test
    public void testMarkRollbackWithRepositoryException() {
        check("rollback", context -> {
            var event = new EventImpl("markRollback", new EventContextImpl());
            var exception = assertThrows(RepositoryException.class,
                    () -> context.getBean(EventService.class).fireEvent(event));
            assertEquals("RepositoryException", exception.getMessage());
            assertEquals(400, exception.getStatusCode());
            assertTrue(TransactionHelper.isTransactionMarkedRollback());
        });
    }

    @Test
    public void testMarkRollbackWithRuntimeException() {
        check("rollback", context -> {
            var event = new EventImpl("markRollback", new EventContextImpl());
            event.getContext().setProperty("RuntimeException", true);
            var exception = assertThrows(RepositoryException.class,
                    () -> context.getBean(EventService.class).fireEvent(event));
            assertEquals("Exception during testRollbackListener sync listener execution, transaction will be rolled back",
                    exception.getMessage());
            assertEquals(500, exception.getStatusCode());
            assertTrue(TransactionHelper.isTransactionMarkedRollback());
            assertThat(exception.getCause()).isInstanceOf(RuntimeException.class).hasMessage("RuntimeException");
        });
    }
}
