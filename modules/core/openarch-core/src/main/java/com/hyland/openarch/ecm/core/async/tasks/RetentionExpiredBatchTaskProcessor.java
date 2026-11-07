/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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

import java.time.Instant;
import java.util.List;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.PropertyException;
import com.hyland.openarch.ecm.core.api.event.CoreEventConstants;
import com.hyland.openarch.ecm.core.api.event.DocumentEventCategories;
import com.hyland.openarch.ecm.core.api.event.DocumentEventTypes;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hyland.openarch.async.tasks.executors.AbstractBatchTaskProcessor;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.executors.BatchTaskExecution;
import java.util.Objects;
import java.util.function.Supplier;

public class RetentionExpiredBatchTaskProcessor extends AbstractBatchTaskProcessor {

    private static final Logger log = LoggerFactory.getLogger(RetentionExpiredBatchTaskProcessor.class);

    public static final String BATCH_RETENTION_EXPIRED_TASK_NAME = "retentionExpired";

    private final Supplier<EventService> events;

    public RetentionExpiredBatchTaskProcessor(BatchTaskExecution execution, Supplier<EventService> events) {
        super(execution);
        this.events = Objects.requireNonNull(events);
    }

    public RetentionExpiredBatchTaskProcessor(TaskProcessorServices services, EventService events) {
        this(BatchTaskExecution.from(services), () -> events);
        Objects.requireNonNull(events);
    }

    @Override
    public String getName() {
        return BATCH_RETENTION_EXPIRED_TASK_NAME;
    }

    @Override
    public void process(BatchTask task, List<String> documentIds, CoreSession session) {
        List<IdRef> refs = documentIds.stream().map(IdRef::new).toList();
        for (DocumentRef ref : refs) {
            // sanity checks
            if (!session.exists(ref)) {
                // document might have been deleted
                log.debug("Document: {} does not exist", ref);
                continue;
            }
            if (!session.isRecord(ref)) {
                log.debug("Document: {} is not a record", ref);
                continue;
            }
            Instant retainUntil = session.getRetainUntil(ref);
            if (retainUntil == null) {
                log.debug("Document: {} was not under retention", ref);
                continue;
            }
            if (isUnderRetention(retainUntil)) {
                log.debug("Document: {} is still under retention: {}", ref, retainUntil);
                continue;
            }

            try {
                // reset retention to null
                session.setRetainUntil(ref, null);
                // send event about retention expired
                sendEvent(session, ref, retainUntil);
            } catch (RepositoryException e) {
                // TODO send to error stream
                log.warn("Cannot reset retention on: {}", ref, e);
            }

        }
        try {
            session.save();
        } catch (PropertyException e) {
            // TODO send to error stream
            log.warn("Cannot save session", e);
        }
    }

    private boolean isUnderRetention(Instant retainUntil) {
        return retainUntil != null && Instant.now().isBefore(retainUntil);
    }

    private void sendEvent(CoreSession session, DocumentRef ref, Instant retainUntil) {
        DocumentModel doc = session.getDocument(ref);
        DocumentEventContext ctx = new DocumentEventContext(session, null, doc);
        ctx.setProperty(CoreEventConstants.REPOSITORY_NAME, session.getRepositoryName());
        ctx.setProperty(DocumentEventContext.CATEGORY_PROPERTY_KEY, DocumentEventCategories.EVENT_DOCUMENT_CATEGORY);
        ctx.setProperty(CoreEventConstants.RETAIN_UNTIL, retainUntil);
        ctx.setProperty(DocumentEventContext.COMMENT_PROPERTY_KEY, retainUntil.toString());
        Event event = ctx.newEvent(DocumentEventTypes.RETENTION_EXPIRED);
        getEventService().fireEvent(event);
    }

    protected EventService getEventService() {
        return Objects.requireNonNull(events.get(), "Event service is not configured");
    }
}
