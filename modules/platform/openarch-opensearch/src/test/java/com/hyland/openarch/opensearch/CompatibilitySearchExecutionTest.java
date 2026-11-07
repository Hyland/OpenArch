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
package com.hyland.openarch.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.LegacyAsyncTasksRuntimeServices;
import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.impl.DocumentModelListImpl;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import com.hyland.openarch.opensearch.tasks.IndexingBatchTaskProcessor;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class CompatibilitySearchExecutionTest {

    @Test
    void compatibilityBatchRetainsLoginTransactionQueryIndexingStatusAndAliasOwners() throws Exception {
        var tasks = mock(TaskService.class);
        var sessions = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        var login = mock(LoginContext.class);
        var search = mock(OpenSearchService.class);
        var task = new BatchTask.Builder("bucketIndexing", "repo", "user", 2)
                .withTaskId("bucketIndexing:test").withDocumentIds(List.of("doc"))
                .withProperties(new HashMap<>(Map.of("syncAlias", true))).build();
        var status = new TaskStatus(task.getTaskId());
        status.setState(TaskStatus.State.RUNNING);
        when(tasks.getStatus(task.getTaskId())).thenReturn(status);
        when(sessions.loginUserOrSystem("user")).thenAnswer(invocation -> {
            assertThat(TransactionHelper.isTransactionActive()).isTrue();
            return login;
        });
        when(sessions.getSession("repo")).thenReturn(session);
        var documents = new DocumentModelListImpl();
        documents.add(document("repo", "doc"));
        when(session.query(anyString())).thenAnswer(invocation -> {
            assertThat(TransactionHelper.isTransactionActive()).isTrue();
            return documents;
        });
        when(search.getIndexNameForRepository("repo")).thenReturn("repo-index");
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
            legacy.when(LegacyAsyncTasksRuntimeServices::batchExecution).thenCallRealMethod();
            runner().withBean(TaskService.class, () -> tasks).withBean(CoreSessionAccess.class, () -> sessions)
                    .withBean(OpenSearchService.class, () -> search).run(context -> {
                        assertThat(context).hasNotFailed();
                        verifyNoInteractions(tasks, sessions, search);
                        legacy.clearInvocations();
                        var processor = (IndexingBatchTaskProcessor) context
                                .getBean("bucketIndexing", TaskProcessorConfiguration.class).processor();
                        processor.process(task);
                        assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
                        assertThat(status.getProcessed()).isEqualTo(1);
                        verify(search).syncSearchAndWriteAlias("repo-index");
                        verify(tasks).setStatus(status);
                        verify(session).save();
                    });
            legacy.verifyNoInteractions();
        }
        verify(login).close();
    }

    @Test
    void compatibilityContextsKeepIndependentAfterCommitCommandsAndDropRollback() {
        var first = mock(OpenSearchService.class);
        var second = mock(OpenSearchService.class);
        var session = mock(CoreSession.class);
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            runner().withBean(OpenSearchService.class, () -> first).run(left ->
                    runner().withBean(OpenSearchService.class, () -> second).run(right -> {
                        TransactionHelper.runInTransaction(() -> {
                            left.getBean(OpenSearchInlineListener.class).handleEvent(
                                    new DocumentEventContext(session, null, document("repo", "same"))
                                            .newEvent("documentCreated"));
                            right.getBean(OpenSearchInlineListener.class).handleEvent(
                                    new DocumentEventContext(session, null, document("other", "same"))
                                            .newEvent("documentCreated"));
                            OpenSearchInlineListener.useSyncIndexing.set(true);
                        });
                        ArgumentCaptor<List<IndexingCommand>> commands = ArgumentCaptor.captor();
                        verify(first).runIndexingWorker(commands.capture());
                        assertThat(commands.getValue()).hasSize(1).allMatch(IndexingCommand::isSync);
                        assertThat(commands.getValue().getFirst().getRepositoryName()).isEqualTo("repo");
                        verify(second).runIndexingWorker(commands.capture());
                        assertThat(commands.getValue()).hasSize(1).allMatch(IndexingCommand::isSync);
                        assertThat(commands.getValue().getFirst().getRepositoryName()).isEqualTo("other");
                        clearInvocations(first, second);
                        TransactionHelper.runInTransaction(() -> {
                            left.getBean(OpenSearchInlineListener.class).handleEvent(
                                    new DocumentEventContext(session, null, document("repo", "rollback"))
                                            .newEvent("documentCreated"));
                            TransactionHelper.setTransactionRollbackOnly();
                        });
                        verify(first, never()).runIndexingWorker(anyList());
                        verify(second, never()).runIndexingWorker(anyList());
                    }));
            legacy.verifyNoInteractions();
        }
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withUserConfiguration(ImperativeTransactionAutoConfiguration.class)
                .withConfiguration(AutoConfigurations.of(NativeSearchIndexingAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy");
    }

    private DocumentModel document(String repository, String id) {
        var document = mock(DocumentModel.class);
        when(document.getRepositoryName()).thenReturn(repository);
        when(document.getId()).thenReturn(id);
        when(document.getPathAsString()).thenReturn("/" + id);
        return document;
    }
}
