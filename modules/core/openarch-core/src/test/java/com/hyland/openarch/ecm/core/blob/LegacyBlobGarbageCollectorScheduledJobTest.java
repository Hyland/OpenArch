/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.hyland.openarch.ecm.core.blob;

import static com.hyland.openarch.ecm.core.blob.BlobGarbageCollectorTaskProcessor.BLOB_GC_TASK_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.runtime.api.Framework;

class LegacyBlobGarbageCollectorScheduledJobTest {

    @Test
    void resolvesTaskServiceAndDelegatesToNativeJob() {
        var tasks = mock(TaskService.class);
        try (var framework = mockStatic(Framework.class)) {
            framework.when(() -> Framework.getService(TaskService.class)).thenReturn(tasks);

            new LegacyBlobGarbageCollectorScheduledJob().run();

            var submitted = ArgumentCaptor.forClass(RepositoryTask.class);
            verify(tasks, times(1)).submitTask(submitted.capture());
            assertThat(submitted.getValue().getTaskName()).isEqualTo(BLOB_GC_TASK_NAME);
            assertThat(submitted.getValue().getRepository()).isNull();
            assertThat(submitted.getValue().getUsername()).isNull();
            framework.verify(() -> Framework.getService(TaskService.class));
        }
    }
}
