/*
 * (C) Copyright 2025-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.async.tasks.scroller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.ScrollResultImpl;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

import com.hyland.openarch.async.tasks.TaskTestConfiguration;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

public class ScrollerTaskProcessorTest {

    @Test
    public void testBatchTask() {
        var taskProcessor = new BatchingScrollerTaskProcessor(
                new TaskProcessorServices(() -> mock(TaskService.class), mock(CoreSessionAccess.class)));
        var scrollerTask = new ScrollerTask.Builder("testTask", "SELECT * FROM SysContent", "test",
                "bob").withBatchSize(50).build();
        var taskBatch = taskProcessor.getBatchTask(scrollerTask, List.of("uuid1", "uuid2"), 1);
        assertThat(taskBatch.getTaskName()).isEqualTo("testTask");
        assertThat(taskBatch.getDocumentIds()).containsExactlyInAnyOrder("uuid1", "uuid2");
        assertThat(taskBatch.getBatchSize()).isEqualTo(50);
        assertThat(taskBatch.getTimestamp()).isEqualTo(scrollerTask.getTimestamp());
        assertThat(taskBatch.getNodeId()).isEqualTo(scrollerTask.getNodeId());
        assertThat(taskBatch.getTaskId()).isEqualTo(scrollerTask.getTaskId() + "-1");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = { 42L })
    void batchTasksPreserveTheParentTimestampInsteadOfTheWorkerTransaction(Long timestamp) {
        try (var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(TransactionHelper::getTransactionStartTime).thenReturn(Instant.ofEpochMilli(1000));
            var scrollerTask = new ScrollerTask.Builder("testTask", "SELECT * FROM SysContent", "test", "bob")
                    .withTimestamp(timestamp).withNodeId("submitting-node").build();
            transactions.when(TransactionHelper::getTransactionStartTime).thenReturn(Instant.ofEpochMilli(2000));
            var processor = new BatchingScrollerTaskProcessor(
                    new TaskProcessorServices(() -> mock(TaskService.class), mock(CoreSessionAccess.class)));

            var batch = processor.getBatchTask(scrollerTask, List.of("uuid1", "uuid2"), 1);

            assertThat(batch.getTimestamp()).isEqualTo(timestamp);
            assertThat(batch.getNodeId()).isEqualTo("submitting-node");
        }
    }

    @Test
    void suppliedScrollerDefersAcquisitionAndPreservesBatchTransactionRestarts() throws Exception {
        var tasks = mock(TaskService.class);
        var session = mock(CoreSession.class);
        var task = new ScrollerTask.Builder("action", "SELECT * FROM SysContent", "repo", "user").build();
        var status = new TaskStatus(task.getTaskId());
        when(tasks.getStatus(task.getTaskId())).thenReturn(status);
        when(session.scroll(eq(task.getQuery()), eq(task.getBatchSize()), anyInt()))
                .thenReturn(new ScrollResultImpl<>("scroll", List.of("first")));
        when(session.scroll("scroll")).thenReturn(new ScrollResultImpl<>("scroll", List.of("second")),
                ScrollResultImpl.emptyResult());
        var logins = new LoginServiceImpl(name -> new SystemPrincipal());
        try (var transactions = mockStatic(TransactionHelper.class)) {
            var sessions = mock(CoreSessionAccess.class);
            var processor = new BatchingScrollerTaskProcessor(() -> tasks, () -> sessions);
            when(sessions.getSystemSession("repo")).thenReturn(session);
            when(sessions.loginUserOrSystem("user"))
                    .thenAnswer(_ -> logins.loginUserOrSystem("user"));
            transactions.when(() -> TransactionHelper.runInTransaction(anyInt(), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        Runnable operation = invocation.getArgument(1);
                        operation.run();
                        return null;
                    });
            processor.process(task);
            transactions.verify(TransactionHelper::commitOrRollbackTransaction, times(2));
            transactions.verify(() -> TransactionHelper.startTransaction(3600), times(2));
        }
        var batches = ArgumentCaptor.forClass(BatchTask.class);
        verify(tasks, times(2)).submitTask(batches.capture());
        assertThat(batches.getAllValues().getFirst().getDocumentIds()).containsExactly("first");
        assertThat(batches.getAllValues().getLast().getDocumentIds()).containsExactly("second");
        assertThat(batches.getAllValues().getLast().getTaskId()).isEqualTo(task.getTaskId() + "-2");
        assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(RepositoryPrincipal.getCurrent()).isNull();
    }

    /**
     * Regression test for the fix restoring the ordering of the terminal {@code COMPLETED} status persistence
     * relative to {@link AbstractScrollerTaskProcessor#handleFinalProcessing}.
     * <p>
     * The scroller query is picked so it matches zero documents, since that path still exercises the exact
     * sequence under test: {@code handlePostProcessing} -&gt; {@code status.setState(COMPLETED)} -&gt;
     * {@code finally} -&gt; {@code asyncTasksService.setStatus(status)} -&gt; {@code handleFinalProcessing}. The
     * underlying {@link CoreSession} is supplied through scoped session access since this module has no
     * dependency on a real repository fixture.
     * <p>
     * The assertion fetches the status fresh from {@link TaskService#getStatus(String)} from within
     * {@code handleFinalProcessing} itself, rather than relying on the local {@code status} variable held by
     * {@link AbstractScrollerTaskProcessor#process(ScrollerTask)}, so it actually proves the status was persisted
     * before {@code handleFinalProcessing} ran.
     */
    @Test
    public void handleFinalProcessingObservesAlreadyPersistedCompletedStatus() {
        new ApplicationContextRunner().withUserConfiguration(TaskTestConfiguration.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var service = context.getBean(TaskService.class);
                    var task = new ScrollerTask.Builder("testTask",
                            "SELECT * FROM SysContent WHERE sys_id = 'no-such-doc'",
                            "test", LoginService.SYSTEM_USERNAME).withBatchSize(50).build();
                    var status = new TaskStatus(task.getTaskId());
                    status.setUsername(task.getUsername());
                    status.setState(TaskStatus.State.SCHEDULED);
                    status.setTask(task.getTaskId());
                    status.setSubmitTime(Instant.now());
                    service.setStatus(status);
                    var session = mock(CoreSession.class);
                    when(session.scroll(eq(task.getQuery()), eq(task.getBatchSize()), anyInt()))
                            .thenReturn(ScrollResultImpl.emptyResult());
                    var access = mock(CoreSessionAccess.class);
                    when(access.getSystemSession(task.getRepository())).thenReturn(session);
                    var login = new LoginServiceImpl(name -> new SystemPrincipal());
                    when(access.loginUserOrSystem(task.getUsername()))
                            .thenAnswer(invocation -> login.loginUserOrSystem(task.getUsername()));
                    var sut = new RecordingScrollerTaskProcessor(new TaskProcessorServices(() -> service, access));
                    sut.process(task);
                    assertThat(sut.observedStateDuringFinalProcessing).isEqualTo(TaskStatus.State.COMPLETED);
                    assertThat(service.getStatus(task.getTaskId()).getState()).isEqualTo(TaskStatus.State.COMPLETED);
                });
    }

    private static final class RecordingScrollerTaskProcessor extends AbstractScrollerTaskProcessor {

        private TaskStatus.State observedStateDuringFinalProcessing;

        RecordingScrollerTaskProcessor(TaskProcessorServices services) {
            super(services);
        }

        @Override
        public String getName() {
            return "recordingScrollerTaskProcessor";
        }

        @Override
        protected void process(ScrollerTask task, List<String> documentIds, int batchNumber) {
            // no-op
        }

        @Override
        protected void handleFinalProcessing(ScrollerTask task, int documentCount, int bucketCount) {
            observedStateDuringFinalProcessing = getTaskService().getStatus(task.getTaskId()).getState();
        }
    }

}
