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
package com.hyland.openarch.ecm.core.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.blob.binary.BinaryManagerStatus;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class NativeBlobGarbageCollectorTaskProcessorTest {

    @AfterEach
    void restoreBlobGarbageCollectorDeleteMode() {
        BlobGarbageCollectorTaskProcessor.DELETE = true;
    }

    @Test
    void declaresRepositoryTaskContract() {
        var fixture = new Fixture();
        var processor = new BlobGarbageCollectorTaskProcessor(fixture.services, mock(DocumentBlobService.class));

        assertThat(processor.getName()).isEqualTo(BlobGarbageCollectorTaskProcessor.BLOB_GC_TASK_NAME);
        assertThat(processor.getTaskClass()).isEqualTo(RepositoryTask.class);
    }

    @Test
    void runsGarbageCollectionInDeleteModeAndReportsCompletion() {
        var fixture = new Fixture();
        var blobs = mock(DocumentBlobService.class);
        when(blobs.garbageCollectBinaries(true)).thenReturn(new BinaryManagerStatus());

        try (var legacy = mockStatic(Framework.class)) {
            new BlobGarbageCollectorTaskProcessor(fixture.services, blobs).process(fixture.task);

            assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
            assertThat(fixture.status.getErrorMessage()).isNull();
            verify(blobs).garbageCollectBinaries(true);
            verify(fixture.tasks).setStatus(fixture.status);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void runsGarbageCollectionInDryRunMode() {
        BlobGarbageCollectorTaskProcessor.DELETE = false;
        var fixture = new Fixture();
        var blobs = mock(DocumentBlobService.class);
        when(blobs.garbageCollectBinaries(false)).thenReturn(new BinaryManagerStatus());

        try (var legacy = mockStatic(Framework.class)) {
            new BlobGarbageCollectorTaskProcessor(fixture.services, blobs).process(fixture.task);

            assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
            verify(blobs).garbageCollectBinaries(false);
            verify(fixture.tasks).setStatus(fixture.status);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void recordsFailureAndRethrowsWithoutClaimingCompletion() {
        var fixture = new Fixture();
        var blobs = mock(DocumentBlobService.class);
        when(blobs.garbageCollectBinaries(true)).thenThrow(new IllegalStateException("GC failed"));

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new BlobGarbageCollectorTaskProcessor(fixture.services, blobs).process(fixture.task))
                    .isInstanceOf(IllegalStateException.class).hasMessage("GC failed");

            assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.SCHEDULED);
            assertThat(fixture.status.getErrorMessage()).isEqualTo("GC failed");
            verify(fixture.tasks).setStatus(fixture.status);
            legacy.verifyNoInteractions();
        }
    }

    private static class Fixture {
        final TaskService tasks = mock(TaskService.class);

        final TaskStatus status = new TaskStatus("task");

        final RepositoryTask task = mock(RepositoryTask.class);

        final TaskProcessorServices services = new TaskProcessorServices(() -> tasks,
                new CoreSessionAccess(() -> mock(CoreSessionService.class),
                        () -> new LoginServiceImpl(name -> () -> name)));

        Fixture() {
            status.setState(TaskStatus.State.SCHEDULED);
            when(task.getTaskId()).thenReturn("task");
            when(tasks.getStatus(any())).thenReturn(status);
        }
    }
}
