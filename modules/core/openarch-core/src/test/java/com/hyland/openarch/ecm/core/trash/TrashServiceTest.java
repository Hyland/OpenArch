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
package com.hyland.openarch.ecm.core.trash;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_IS_TRASHED;
import static com.hyland.openarch.ecm.core.api.trash.TrashService.DISABLE_TRASH_RENAMING;
import static com.hyland.openarch.ecm.core.api.trash.TrashService.DOCUMENT_TRASHED;
import static com.hyland.openarch.ecm.core.event.async.TrashBatchTaskProcessor.BATCH_TRASH_TASK_NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class TrashServiceTest {

    @Test
    void preservesPrivilegedWritesEventsAndDescendantSubmission() {
        var fixture = new Fixture();
        when(fixture.session.hasChildren(fixture.ref)).thenReturn(true);
        var timestamp = Instant.parse("2026-01-01T00:00:00Z");
        try (var caller = new LoginContext(fixture.principal);
                var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(TransactionHelper::getTransactionStartTime).thenReturn(timestamp);
            fixture.service.trashDocuments(List.of(fixture.document));
            verify(fixture.systemDocument).setPropertyValue(SYS_IS_TRASHED, true);
            verify(fixture.events).fireEvent(argThat(event ->
                    event.getName().equals(DOCUMENT_TRASHED) && event.getContext().getPrincipal() == fixture.principal));
            verify(fixture.tasks).submitTask(argThat(task ->
                    task instanceof ScrollerTask scroller && BATCH_TRASH_TASK_NAME.equals(scroller.getBulkTaskName())
                            && scroller.getTimestamp() == null));
            verify(fixture.session).save();
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
        }
        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }

    @Test
    void restoresTheCallerWhenThePrivilegedWriteFails() {
        var fixture = new Fixture();
        doThrow(new IllegalStateException("write failed")).when(fixture.systemDocument)
                                                        .setPropertyValue(SYS_IS_TRASHED, true);
        try (var caller = new LoginContext(fixture.principal)) {
            assertThatThrownBy(() -> fixture.service.trashDocuments(List.of(fixture.document)))
                    .isInstanceOf(IllegalStateException.class).hasMessage("write failed");
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
        }
    }

    @Test
    void untrashUsesTheSameInjectedSystemSessionPath() {
        var fixture = new Fixture();
        try (var caller = new LoginContext(fixture.principal)) {
            fixture.service.untrashDocuments(List.of(fixture.document));
            verify(fixture.systemDocument).setPropertyValue(SYS_IS_TRASHED, false);
            verify(fixture.session).save();
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
        }
    }

    static class Fixture {
        final RepositoryPrincipal principal = mock(RepositoryPrincipal.class);
        final CoreSession session = mock(CoreSession.class);
        final CoreSession systemSession = mock(CoreSession.class);
        final CoreSessionService sessions = mock(CoreSessionService.class);
        final DocumentModel document = mock(DocumentModel.class);
        final DocumentModel systemDocument = mock(DocumentModel.class);
        final EventService events = mock(EventService.class);
        final TaskService tasks = mock(TaskService.class);
        final IdRef ref = new IdRef("doc");
        final TrashServiceImpl service = new TrashServiceImpl(events, tasks,
                new CoreSessionAccess(() -> sessions,
                        () -> new LoginServiceImpl(name -> () -> name)));

        Fixture() {
            when(principal.getId()).thenReturn("caller");
            when(session.getRepositoryName()).thenReturn("repo");
            when(session.getPrincipal()).thenReturn(principal);
            when(session.canRemoveDocument(ref)).thenReturn(true);
            when(document.getCoreSession()).thenReturn(session);
            when(document.getRef()).thenReturn(ref);
            when(document.getId()).thenReturn("doc");
            when(document.getParentRef()).thenReturn(new IdRef("parent"));
            when(document.getContextData(DISABLE_TRASH_RENAMING)).thenReturn(true);
            when(document.getContextData()).thenReturn(Map.of());
            when(systemSession.getDocument(ref)).thenReturn(systemDocument);
            when(sessions.createCoreSession(eq("repo"), any())).thenAnswer(invocation -> {
                assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                assertThat(LoginContext.getCurrentPrincipal().getName()).isEqualTo("caller");
                assertThat(invocation.<RepositoryPrincipal> getArgument(1)).isEqualTo(new SystemPrincipal("caller"));
                return systemSession;
            });
        }
    }
}
