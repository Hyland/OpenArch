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
package com.hyland.openarch.ecm.core.event.raiser;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.runtime.api.Framework;

class LegacyDocumentEventSenderServiceTest {

    @Test
    void doesNotResolveLegacyServicesWhenThereAreNoDocuments() {
        try (var framework = mockStatic(Framework.class);
                var coreInstance = mockStatic(CoreInstance.class)) {
            new LegacyDocumentEventSenderService().sendDocumentEvents("repo", "changed",
                    Set.of(), null, Map.of());

            framework.verifyNoInteractions();
            coreInstance.verifyNoInteractions();
        }
    }

    @Test
    void resolvesLegacyServicesAndDelegatesDocumentEventSending() {
        var events = mock(EventService.class);
        var session = mock(CoreSession.class);
        when(session.getDocument(new IdRef("doc"))).thenReturn(mock(DocumentModel.class));

        try (var framework = mockStatic(Framework.class);
                var coreInstance = mockStatic(CoreInstance.class)) {
            framework.when(() -> Framework.getService(EventService.class)).thenReturn(events);
            coreInstance.when(() -> CoreInstance.getCoreSessionSystem("repo")).thenReturn(session);

            new LegacyDocumentEventSenderService().sendDocumentEvents("repo", "changed",
                    Set.of("doc"), null, Map.of());

            verify(events).fireEvent(argThat(event -> event.getName().equals("changed")));
            coreInstance.verify(() -> CoreInstance.getCoreSessionSystem("repo"));
        }
    }
}
