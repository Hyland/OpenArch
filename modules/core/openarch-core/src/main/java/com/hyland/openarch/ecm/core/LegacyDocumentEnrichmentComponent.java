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
package com.hyland.openarch.ecm.core;

import java.util.List;

import com.hyland.openarch.ecm.core.api.DocumentEnricher;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentContext;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.runtime.api.Framework;

/** Provides document enricher contributions for the legacy XML component. */
public class LegacyDocumentEnrichmentComponent implements DocumentEnrichmentService {

    private static final String XP_ENRICHERS = "enrichers";

    private volatile DocumentEnrichmentComponent delegate = new DocumentEnrichmentComponent(List.of());

    public void start() {
        DocumentEnricherRegistry registry = Framework.getRuntime().getComponentManager()
                .<DocumentEnricherRegistry> getExtensionPointRegistry(
                        "com.hyland.openarch.ecm.core.DocumentEnrichmentService", XP_ENRICHERS)
                .orElseThrow(() -> new IllegalStateException("No document enricher registry"));
        var enrichers = registry.<DocumentEnricherDescriptor> getContributionValues()
                .stream()
                .map(DocumentEnricherDescriptor::getEnricher)
                .toList();
        delegate = new DocumentEnrichmentComponent(enrichers);
    }

    public void stop() {
        delegate = new DocumentEnrichmentComponent(List.of());
    }

    @Override
    public void enrichOnCreate(DocumentEnrichmentContext context) {
        delegate.enrichOnCreate(context);
    }

    @Override
    public void enrichOnUpdate(DocumentEnrichmentContext context) {
        delegate.enrichOnUpdate(context);
    }
}
