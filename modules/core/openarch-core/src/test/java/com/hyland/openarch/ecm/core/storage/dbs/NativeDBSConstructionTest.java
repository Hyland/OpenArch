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
package com.hyland.openarch.ecm.core.storage.dbs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import java.util.ArrayList;
import java.util.List;

import jakarta.transaction.Status;

import org.junit.jupiter.api.Test;

import io.dropwizard.metrics5.MetricRegistry;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.DocumentTask;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.api.validation.DocumentValidationService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiserService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventSenderService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.pubsub.PubSubService;

class NativeDBSConstructionTest {

    @Test
    void rejectsMissingRepositoryOwnersBeforeAcquiringAConnection() {
        var repository = mock(DBSRepository.class);
        assertThatThrownBy(() -> new DBSTransactionState(repository, mock(DBSSession.class)))
                .isInstanceOf(NullPointerException.class).hasMessage("DBS repository services are required");
        assertThatThrownBy(() -> new DBSSession(repository))
                .isInstanceOf(NullPointerException.class).hasMessage("DBS repository services are required");
        verify(repository, never()).getConnection();
        verify(repository, never()).getFulltextConfiguration();
        var session = mock(DBSSession.class);
        assertThatThrownBy(() -> new DBSDocument(new DBSDocumentState(), null, session, false))
                .isInstanceOf(NullPointerException.class).hasMessage("DBS repository services are required");
        verify(session, never()).getSchemaManager();
    }

    @Test
    void closesTheConnectionIfTransactionStateDependencyInitializationFails() {
        var fixture = new Fixture();
        when(fixture.services.security().getSecurityPolicyService("repo"))
                .thenThrow(new IllegalStateException("policy initialization failed"));
        assertThatThrownBy(() -> new DBSTransactionState(fixture.repository, mock(DBSSession.class)))
                .hasMessage("policy initialization failed");
        verify(fixture.connection).close();
    }

    @Test
    void closesTheTransactionConnectionIfSessionInitializationFails() {
        var fixture = new Fixture();
        when(fixture.repository.getFulltextConfiguration()).thenThrow(new IllegalStateException("model not ready"));
        assertThatThrownBy(() -> new DBSSession(fixture.repository)).hasMessage("model not ready");
        verify(fixture.connection).close();
    }

    @Test
    void afterCommitTasksAreSharedWithinButNotBetweenContexts() {
        var first = new Fixture();
        var second = new Fixture();
        var firstTask = mock(DocumentTask.class);
        var sameContextTask = mock(DocumentTask.class);
        var secondTask = mock(DocumentTask.class);
        var firstTransaction = new DBSTransactionState(first.repository, mock(DBSSession.class));
        var secondTransaction = new DBSTransactionState(second.repository, mock(DBSSession.class));
        first.services.bufferedTasks().tasks.set(new ArrayList<>(List.of(firstTask, sameContextTask)));
        second.services.bufferedTasks().tasks.set(new ArrayList<>(List.of(secondTask)));
        firstTransaction.afterCompletion(Status.STATUS_COMMITTED);
        verify(first.tasks).submitTask(firstTask);
        verify(first.tasks).submitTask(sameContextTask);
        verify(second.tasks, never()).submitTask(any());
        assertThat(first.services.bufferedTasks().tasks.get()).isNull();
        assertThat(second.services.bufferedTasks().tasks.get()).containsExactly(secondTask);
        secondTransaction.afterCompletion(Status.STATUS_ROLLEDBACK);
        assertThat(second.services.bufferedTasks().tasks.get()).isNull();
        firstTransaction.close();
        secondTransaction.close();
    }

    static class Fixture {
        final TaskService tasks = mock(TaskService.class);
        final PubSubService pubSub = mock(PubSubService.class);
        final DBSRepository repository = mock(DBSRepository.class);
        final DBSConnection connection = mock(DBSConnection.class);
        final DBSRepositoryServices services = new DBSRepositoryServices(mock(TypeService.class),
                mock(SecurityService.class), mock(DocumentBlobService.class), mock(DocumentEnrichmentService.class),
                mock(DocumentValidationService.class), mock(RepositoryManager.class), mock(ClusterService.class),
                mock(EventService.class), () -> tasks, () -> mock(CoreSessionService.class),
                () -> mock(DocumentEventRaiserService.class), () -> mock(DocumentEventSenderService.class),
                () -> pubSub, new MetricRegistry(), false, -1, RetentionAccessPolicy.DEFAULT,
                new DBSRepositoryServices.TaskBuffer());

        Fixture() {
            when(repository.getName()).thenReturn("repo");
            when(repository.getServices()).thenReturn(services);
            when(repository.getConnection()).thenReturn(connection);
        }
    }
}
