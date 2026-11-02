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

import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentNotFoundException;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.ecm.core.event.impl.EventImpl;
import com.hyland.openarch.runtime.api.Framework;

import java.io.Serializable;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.function.Function;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventCategories.EVENT_DOCUMENT_CATEGORY;

/**
 * Sends document events through an event service and a scoped system-session resolver.
 * <p>
 * The event sending logic was extracted from {@code DBSTransactionState} so that it can be reused
 * and unit-tested independently of the transaction state.
 */
public class DocumentEventSenderComponent implements DocumentEventSenderService {

    private final EventService eventService;

    private final Function<String, CoreSession> systemSessions;

    public DocumentEventSenderComponent() {
        eventService = null;
        systemSessions = CoreInstance::getCoreSessionSystem;
    }

    /** The resolver returns an existing scoped system session; this service does not close it. */
    public DocumentEventSenderComponent(EventService eventService, Function<String, CoreSession> systemSessions) {
        this.eventService = Objects.requireNonNull(eventService);
        this.systemSessions = Objects.requireNonNull(systemSessions);
    }

    @Override
    public void sendDocumentEvents(String repositoryName, String eventName, Set<String> ids, RepositoryPrincipal principal,
            Map<String, Map<String, Serializable>> contextPropertiesById) {
        if (ids.isEmpty()) {
            return;
        }
        // send a core event for each document in the list
        long time = System.currentTimeMillis(); // make sure all events have the same time
        EventService service = eventService == null ? Framework.getService(EventService.class) : eventService;
        CoreSession coreSession = systemSessions.apply(repositoryName);
        for (String id : ids) {
            DocumentModel doc;
            try {
                doc = coreSession.getDocument(new IdRef(id));
            } catch (DocumentNotFoundException e) {
                // old doc (UnknownDocumentType), don't send event
                continue;
            }
            DocumentEventContext context = new DocumentEventContext(coreSession, principal, doc);
            context.setCategory(EVENT_DOCUMENT_CATEGORY);
            if (contextPropertiesById != null) {
                Map<String, Serializable> contextProperties = contextPropertiesById.get(id);
                if (contextProperties != null) {
                    context.getProperties().putAll(contextProperties);
                }
            }
            Event event = new EventImpl(eventName, context, Event.FLAG_NONE, time);
            service.fireEvent(event);
        }
    }
}
