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

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.hyland.openarch.ecm.core.event.LegacyEventRuntimeServices;

/**
 * Dispatches document modifications to injected or legacy-contributed raisers.
 * <p>
 * It acts as a central hub responsible for raising different kinds of document events (for example
 * {@code DOCUMENT_UPDATED} or {@code DOCUMENT_BLOB_MODIFIED}). Distributions contribute a
 * {@link DocumentEventRaiser}; {@link #raiseEvent} invokes each raiser in configured order.
 *
 */
public class DocumentEventRaiserComponent implements DocumentEventRaiserService {

    private static final Logger log = LoggerFactory.getLogger(DocumentEventRaiserComponent.class);
    protected static final String XP_RAISERS = "raisers";
    /** Contributed raisers, resolved at {@link #start()}. */
    @SuppressWarnings("java:S3077") // The list reference is guarded; entries are populated on start.
    private volatile List<DocumentEventRaiser> raisers = List.of();

    private final List<DocumentEventRaiser> configuredRaisers;

    public DocumentEventRaiserComponent() {
        configuredRaisers = null;
    }

    public DocumentEventRaiserComponent(List<DocumentEventRaiser> raisers) {
        configuredRaisers = List.copyOf(raisers);
    }

    // ------------------------------------------------------------------
    // Lifecycle
    // ------------------------------------------------------------------

    /**
     * Initializes the injected raisers, or resolves legacy descriptors on the compatibility path.
     */
    public void start() {
        if (configuredRaisers != null) {
            raisers = configuredRaisers;
        } else {
            DocumentEventRaiserRegistry registry;
            try {
                registry = LegacyEventRuntimeServices.extensionRegistry(
                        "com.hyland.openarch.ecm.core.event.raise.DocumentEventRaiserService", XP_RAISERS);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("No document event raiser registry", e);
            }
            raisers = registry.<DocumentEventRaiserDescriptor> getContributionValues()
                      .stream()
                      .map(DocumentEventRaiserDescriptor::getRaiser)
                      .toList();
        }
        log.debug("Registered {} document event raiser(s)", raisers.size());
    }

    public void stop() {
        raisers = List.of();
    }

    @Override
    public void raiseEvent(DocumentEventRaiserContext context) {
        raisers.forEach(raiser -> raiser.raise(context));
    }
}
