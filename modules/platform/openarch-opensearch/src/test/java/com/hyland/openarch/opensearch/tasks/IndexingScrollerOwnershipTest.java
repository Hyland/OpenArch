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
package com.hyland.openarch.opensearch.tasks;

import static com.hyland.openarch.opensearch.OpenSearchServiceImpl.PROPERTY_REINDEXING_COMMAND;
import static com.hyland.openarch.opensearch.tasks.IndexingScrollerTaskProcessor.PROPERTY_SYNC_ALIAS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.hyland.openarch.async.tasks.LegacyAsyncTasksRuntimeServices;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;

class IndexingScrollerOwnershipTest {

    @Test
    void nativeAndLegacyCallbacksRetainSyncAliasPostProcessingAndBatchIds() {
        var task = new ScrollerTask.Builder("bucketIndexing", "SELECT * FROM SysContent", "repo", "user")
                .withProperties(Map.of(PROPERTY_SYNC_ALIAS, true, PROPERTY_REINDEXING_COMMAND, true)).build();
        for (boolean legacyMode : List.of(false, true)) {
            var tasks = mock(TaskService.class);
            try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
                var sessions = mock(CoreSessionAccess.class);
                IndexingScrollerTaskProcessor processor = legacyMode
                        ? new IndexingScrollerTaskProcessor(() -> tasks, () -> sessions)
                        : new IndexingScrollerTaskProcessor(
                                new TaskProcessorServices(() -> tasks, sessions));
                legacy.verifyNoInteractions();
                processor.process(task, List.of(), 1);
                processor.process(task, List.of("doc"), 1);
                processor.handlePostProcessing(task);
                legacy.verifyNoInteractions();
            }
            var submitted = ArgumentCaptor.forClass(BatchTask.class);
            verify(tasks, times(2)).submitTask(submitted.capture());
            var batch = submitted.getAllValues().getFirst();
            var sync = submitted.getAllValues().getLast();
            assertThat(batch.getTaskId()).isEqualTo(task.getTaskId() + "-1");
            assertThat(batch.getDocumentIds()).containsExactly("doc");
            assertThat(batch.getProperties()).containsEntry(PROPERTY_SYNC_ALIAS, false)
                    .containsEntry(PROPERTY_REINDEXING_COMMAND, true);
            assertThat(sync.getTaskId()).isEqualTo(task.getTaskId() + "-0");
            assertThat(sync.getDocumentIds()).isEmpty();
            assertThat(sync.getProperties()).containsEntry(PROPERTY_SYNC_ALIAS, true);
        }
    }
}
