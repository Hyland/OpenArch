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

import com.hyland.openarch.common.utils.ExceptionUtils;

import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dispatches document modifications to injected raisers.
 * <p>
 * It acts as a central hub responsible for raising different kinds of document events (for example
 * {@code DOCUMENT_UPDATED} or {@code DOCUMENT_BLOB_MODIFIED}). Distributions contribute a
 * {@link DocumentEventRaiser}; {@link #raiseEvent} invokes each raiser in configured order.
 *
 */
public class DocumentEventRaiserServiceImpl implements DocumentEventRaiserService {

    private boolean started;

    private static final Logger log = LoggerFactory.getLogger(DocumentEventRaiserServiceImpl.class);
    /** Configured raisers, activated at {@link #start()}. */
    @SuppressWarnings("java:S3077") // The list reference is guarded; entries are populated on start.
    private volatile List<DocumentEventRaiser> raisers = List.of();

    private final List<DocumentEventRaiser> configuredRaisers;

    public DocumentEventRaiserServiceImpl(List<DocumentEventRaiser> raisers) {
        configuredRaisers = List.copyOf(raisers);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Initializes the configured raisers.
     */
    @PostConstruct
    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        ExceptionUtils.runWithCleanup(() -> {
            raisers = configuredRaisers;
            log.debug("Registered {} document event raiser(s)", raisers.size());
        }, this::stop);
    }

    @PreDestroy
    public synchronized void stop() {
        if (!started) {
            return;
        }
        started = false;
        raisers = List.of();
    }

    @Override
    public void raiseEvent(DocumentEventRaiserContext context) {
        raisers.forEach(raiser -> raiser.raise(context));
    }
}
