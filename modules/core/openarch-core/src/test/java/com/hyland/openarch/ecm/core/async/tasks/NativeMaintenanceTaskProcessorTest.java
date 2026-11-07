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
package com.hyland.openarch.ecm.core.async.tasks;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.RETENTION_EXPIRED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.blob.BlobGarbageCollectorTaskProcessor;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.blob.ComputeDigestHelper;
import com.hyland.openarch.ecm.core.blob.binary.BinaryManagerStatus;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.Framework;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import static org.mockito.Mockito.mockStatic;

class NativeMaintenanceTaskProcessorTest {

    @Test
    void suppliedMaintenanceOwnersResolveOnlyOnExecution() {
        var fixture = new Fixture();
        var resolutions = new AtomicInteger();
        Supplier<TaskProcessorServices> services = () -> {
            resolutions.incrementAndGet();
            return fixture.services;
        };
        var cleanup = new CleanupOrphansTaskProcessor(services);
        var aces = new UpdateACEStatusTaskProcessor(services);
        assertThat(resolutions.get()).isZero();
        assertThat(cleanup.getTaskService()).isSameAs(fixture.tasks);
        assertThat(aces.getTaskService()).isSameAs(fixture.tasks);
        assertThat(resolutions.get()).isEqualTo(2);
    }

    @Test
    void suppliedDigestAndGarbageCollectionOwnersPreserveCompletion() {
        var fixture = new Fixture();
        var helper = mock(ComputeDigestHelper.class);
        var blobs = mock(DocumentBlobService.class);
        var resolutions = new AtomicInteger();
        Supplier<TaskService> tasks = () -> {
            resolutions.incrementAndGet();
            return fixture.tasks;
        };
        var gc = new BlobGarbageCollectorTaskProcessor(tasks, () -> blobs);
        var digest = new ComputeDigestTaskProcessor(tasks, (provider, key) -> helper);
        assertThat(resolutions.get()).isZero();
        var task = mock(RepositoryTask.class);
        when(task.getTaskId()).thenReturn("task");
        var digestTask = mock(ComputeDigestTask.class);
        when(digestTask.getTaskId()).thenReturn("task");
        try (var framework = mockStatic(Framework.class)) {
            gc.process(task);
            digest.process(digestTask);
            framework.verifyNoInteractions();
        }
        verify(blobs).garbageCollectBinaries(true);
        verify(helper).computeAndReplaceDigest();
        assertThat(resolutions.get()).isEqualTo(2);
        assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(fixture.status.getProcessed()).isEqualTo(1);
    }

    @Test
    void garbageCollectionUsesInjectedServicesAndReportsCompletion() {
        var fixture = new Fixture();
        var blobs = mock(DocumentBlobService.class);
        when(blobs.garbageCollectBinaries(true)).thenReturn(new BinaryManagerStatus());
        var task = mock(RepositoryTask.class);
        when(task.getTaskId()).thenReturn("task");
        new BlobGarbageCollectorTaskProcessor(fixture.services, blobs).process(task);
        assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        verify(fixture.tasks).setStatus(fixture.status);
    }

    @Test
    void garbageCollectionFailureRetainsItsErrorAndDoesNotClaimSuccess() {
        var fixture = new Fixture();
        var blobs = mock(DocumentBlobService.class);
        when(blobs.garbageCollectBinaries(true)).thenThrow(new IllegalStateException("GC failed"));
        var task = mock(RepositoryTask.class);
        when(task.getTaskId()).thenReturn("task");
        assertThatThrownBy(() -> new BlobGarbageCollectorTaskProcessor(fixture.services, blobs).process(task))
                .hasMessage("GC failed");
        assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.SCHEDULED);
        assertThat(fixture.status.getErrorMessage()).isEqualTo("GC failed");
        verify(fixture.tasks).setStatus(fixture.status);
    }

    @Test
    void retentionExpiryPublishesThroughTheInjectedEventService() {
        var fixture = new Fixture();
        var session = mock(CoreSession.class);
        var document = mock(DocumentModel.class);
        var events = mock(EventService.class);
        var ref = new IdRef("doc");
        when(session.exists(ref)).thenReturn(true);
        when(session.isRecord(ref)).thenReturn(true);
        when(session.getRetainUntil(ref)).thenReturn(Instant.now().minusSeconds(10));
        when(session.getDocument(ref)).thenReturn(document);
        new RetentionExpiredBatchTaskProcessor(fixture.services, events).process(null, List.of("doc"), session);
        verify(session).setRetainUntil(ref, null);
        verify(events).fireEvent(argThat(event -> RETENTION_EXPIRED.equals(event.getName())));
        verify(session).save();
    }

    @Test
    void digestTaskUsesItsInjectedHelperAndReportsProcessedStatus() {
        var fixture = new Fixture();
        var helper = mock(ComputeDigestHelper.class);
        var task = mock(ComputeDigestTask.class);
        when(task.getTaskId()).thenReturn("task");
        when(task.getBlobProviderId()).thenReturn("provider");
        when(task.getKey()).thenReturn("key");
        new ComputeDigestTaskProcessor(fixture.services, (provider, key) -> {
            assertThat(provider).isEqualTo("provider");
            assertThat(key).isEqualTo("key");
            return helper;
        }).process(task);
        verify(helper).computeAndReplaceDigest();
        assertThat(fixture.status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(fixture.status.getProcessed()).isEqualTo(1);
    }

    static class Fixture {
        final TaskService tasks = mock(TaskService.class);
        final TaskStatus status = new TaskStatus("task");
        final TaskProcessorServices services = new TaskProcessorServices(() -> tasks,
                new CoreSessionAccess(() -> mock(CoreSessionService.class),
                        () -> new LoginServiceImpl(name -> () -> name)));

        Fixture() {
            status.setState(TaskStatus.State.SCHEDULED);
            when(tasks.getStatus(any())).thenReturn(status);
        }
    }
}
