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

import java.util.Objects;

import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_UPDATED;

/**
 * {@link DocumentEventRaiser} bound to the {@code DOCUMENT_UPDATED} event. Builds a
 * {@link DocumentEventContext} from the {@link DocumentEventRaiserContext} and fires the event
 * through the {@link EventService}.
 *
 */
public class DocumentUpdatedEventRaiser implements DocumentEventRaiser {

    private static final Logger log = LoggerFactory.getLogger(DocumentUpdatedEventRaiser.class);

    private final DocumentEventSenderService sender;

    protected DocumentUpdatedEventRaiser() {
        sender = null;
    }

    public DocumentUpdatedEventRaiser(DocumentEventSenderService sender) {
        this.sender = Objects.requireNonNull(sender);
    }

    @Override
    public void raise(DocumentEventRaiserContext context) {
        if (context.getSession() == null) {
            log.debug("No session available, skipping raising '{}' events for {} document(s)", DOCUMENT_UPDATED,
                    context.getDirtyPropDocIds().size());
            return;
        }
        log.debug("Raising '{}' events for {} document(s)", DOCUMENT_UPDATED,
                context.getDirtyPropDocIds().size());
        DocumentEventSenderService documentEventSender = sender == null ? getLegacySender() : sender;
        documentEventSender.sendDocumentEvents(context.getSession().getRepositoryName(), DOCUMENT_UPDATED,
                context.getDirtyPropDocIds(), context.getPrincipal(), context.getContextForDocsWithDirtyProps());
    }

    protected DocumentEventSenderService getLegacySender() {
        return Objects.requireNonNull(sender, "Document event sender is not configured");
    }
}
