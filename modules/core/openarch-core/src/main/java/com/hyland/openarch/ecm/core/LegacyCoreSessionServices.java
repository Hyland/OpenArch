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

import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.metrics.MetricsService;

import java.util.concurrent.ConcurrentHashMap;

import io.dropwizard.metrics5.Counter;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

/** Provides Framework services for legacy session and document facades. */
public final class LegacyCoreSessionServices {

    private static class Metrics {
        private static final MetricRegistry REGISTRY = SharedMetricRegistries.getOrCreate(MetricsService.class.getName());

        private static final ConcurrentHashMap<String, Counter> DELETE_DOC_COUNT = new ConcurrentHashMap<>();
    }

    private LegacyCoreSessionServices() {
    }

    public static MetricRegistry metrics() {
        return Metrics.REGISTRY;
    }

    public static Counter deletionCounter(String repositoryName) {
        return Metrics.DELETE_DOC_COUNT.computeIfAbsent(repositoryName, name -> Metrics.REGISTRY.counter(
                MetricName.build("nuxeo", "repositories", "repository", "documents", "delete")
                        .tagged("repository", name)));
    }

    public static RepositoryService repositories() {
        return Framework.getService(RepositoryService.class);
    }

    public static SecurityService security() {
        return Framework.getService(SecurityService.class);
    }

    public static DocumentEnrichmentService enrichment() {
        return Framework.getService(DocumentEnrichmentService.class);
    }

    public static EventService events() {
        return Framework.getService(EventService.class);
    }

    public static TrashService trash() {
        return Framework.getService(TrashService.class);
    }
}
