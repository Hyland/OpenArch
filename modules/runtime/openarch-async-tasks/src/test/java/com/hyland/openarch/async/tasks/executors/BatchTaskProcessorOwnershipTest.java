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
package com.hyland.openarch.async.tasks.executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.LegacyAsyncTasksRuntimeServices;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class BatchTaskProcessorOwnershipTest {

    @Test
    void nativePartitionsUseInjectedScopesAndCompleteAfterPostProcessing() throws Exception {
        var tasks = mock(TaskService.class);
        var access = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        var logins = new LoginServiceImpl(name -> new SystemPrincipal());
        when(access.getSession("repo")).thenReturn(session);
        when(access.loginUserOrSystem("user")).thenAnswer(_ -> logins.loginUserOrSystem("user"));
        doAnswer(invocation -> {
            java.util.function.Consumer<CoreSession> operation = invocation.getArgument(1);
            operation.accept(session);
            return null;
        }).when(access).doPrivileged(eq("repo"), any());
        var task = task("repo");
        var status = new TaskStatus(task.getTaskId());
        status.setState(TaskStatus.State.SCHEDULED);
        when(tasks.getStatus(task.getTaskId())).thenReturn(status);
        var processor = new RecordingProcessor(BatchTaskExecution.from(new TaskProcessorServices(() -> tasks, access)),
                status);
        try (var framework = mockStatic(Framework.class); var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(anyInt(), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable operation = invocation.getArgument(1);
                        operation.run();
                        return null;
                    });
            processor.process(task);
            transactions.verify(() -> TransactionHelper.runInTransaction(eq(17), any(Runnable.class)), times(2));
            framework.verifyNoInteractions();
        }
        assertThat(processor.batches).containsExactly(List.of("first", "second"), List.of("third"));
        assertThat(processor.sessions).containsExactly(session, session);
        assertThat(processor.privilegedSession).isSameAs(session);
        assertThat(processor.postState).isEqualTo(TaskStatus.State.SCHEDULED);
        assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(status.getProcessed()).isEqualTo(3);
        verify(tasks).setStatus(status);
        assertThat(RepositoryPrincipal.getCurrent()).isNull();
    }

    @Test
    void legacyExecutionDefersLookupAndPreservesRepositorylessPartitions() throws Exception {
        var task = task(null);
        var tasks = mock(TaskService.class);
        var status = new TaskStatus(task.getTaskId());
        status.setState(TaskStatus.State.SCHEDULED);
        var logins = new LoginServiceImpl(name -> new SystemPrincipal());
        RecordingProcessor processor;
        try (var framework = mockStatic(Framework.class)) {
            processor = new RecordingProcessor(LegacyAsyncTasksRuntimeServices.batchExecution(), status);
            new SetPropertiesBatchTaskProcessor(LegacyAsyncTasksRuntimeServices.batchExecution());
            new SetSystemPropertiesBatchTaskProcessor(LegacyAsyncTasksRuntimeServices.batchExecution());
            new UpdateReadAclsBatchTaskProcessor(LegacyAsyncTasksRuntimeServices.batchExecution());
            framework.verifyNoInteractions();
        }
        when(tasks.getStatus(task.getTaskId())).thenReturn(status);
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class);
                var transactions = mockStatic(TransactionHelper.class)) {
            legacy.when(() -> LegacyAsyncTasksRuntimeServices.getService(TaskService.class)).thenReturn(tasks);
            legacy.when(() -> LegacyAsyncTasksRuntimeServices.loginUserOrSystem("user"))
                    .thenAnswer(_ -> logins.loginUserOrSystem("user"));
            transactions.when(() -> TransactionHelper.runInTransaction(anyInt(), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable operation = invocation.getArgument(1);
                        operation.run();
                        return null;
                    });
            processor.process(task);
            legacy.verify(() -> LegacyAsyncTasksRuntimeServices.loginUserOrSystem("user"), times(2));
            legacy.verify(() -> LegacyAsyncTasksRuntimeServices.getService(TaskService.class));
            legacy.verifyNoMoreInteractions();
        }
        assertThat(processor.sessions).containsExactly(null, null);
        assertThat(status.getProcessed()).isEqualTo(3);
        assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(RepositoryPrincipal.getCurrent()).isNull();
    }

    @Test
    void loginFailureDoesNotRunOrCompleteTheBatch() {
        var tasks = mock(TaskService.class);
        var status = new TaskStatus("batch");
        var failure = new LoginException("denied");
        var processor = new RecordingProcessor(new BatchTaskExecution(() -> tasks, _ -> mock(CoreSession.class),
                _ -> { throw failure; }, (_, _) -> {}), status);
        try (var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(anyInt(), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable operation = invocation.getArgument(1);
                        operation.run();
                        return null;
                    });
            assertThatThrownBy(() -> processor.process(task("repo"))).isInstanceOf(RepositoryException.class)
                    .hasCause(failure);
        }
        assertThat(processor.batches).isEmpty();
        assertThat(processor.postState).isNull();
        org.mockito.Mockito.verifyNoInteractions(tasks);
    }

    private static BatchTask task(String repository) {
        return new BatchTask.Builder("recording", repository, "user", 2).withTaskId("batch")
                .withBatchTransactionTimeout(17L).withDocumentIds(List.of("first", "second", "third")).build();
    }

    private static class RecordingProcessor extends AbstractBatchTaskProcessor {

        private final TaskStatus status;

        private final List<List<String>> batches = new ArrayList<>();

        private final List<CoreSession> sessions = new ArrayList<>();

        private CoreSession privilegedSession;

        private TaskStatus.State postState;

        RecordingProcessor(BatchTaskExecution execution, TaskStatus status) {
            super(execution);
            this.status = status;
        }

        @Override
        public String getName() {
            return "recording";
        }

        @Override
        protected void process(BatchTask task, List<String> documentIds, CoreSession session) {
            batches.add(List.copyOf(documentIds));
            sessions.add(session);
            if (session != null) {
                doPrivileged(task.getRepository(), scoped -> privilegedSession = scoped);
            }
        }

        @Override
        protected void handlePostProcessing(BatchTask task) {
            postState = status.getState();
        }
    }
}
