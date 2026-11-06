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

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.validation.DocumentValidationService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiserService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventSenderService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.ClusterService;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

/** Provides Framework services for legacy-owned DBS repositories and sessions. */
public final class LegacyDBSRuntimeServices {

    private static class Metrics {
        private static final MetricRegistry REGISTRY = SharedMetricRegistries.getOrCreate(
                com.hyland.openarch.runtime.metrics.MetricsService.class.getName());
    }

    private LegacyDBSRuntimeServices() {
    }

    public static SecurityService security() {
        return Framework.getService(SecurityService.class);
    }

    public static TypeService types() {
        return Framework.getService(TypeService.class);
    }

    public static DBSRepositoryService repositoryService() {
        return Framework.getService(DBSRepositoryService.class);
    }

    public static ClusterService cluster() {
        return Framework.getService(ClusterService.class);
    }

    public static void registerRepository(Repository repository) {
        Framework.getService(RepositoryManager.class).addRepository(repository);
    }

    public static DocumentBlobService blobs() {
        return Framework.getService(DocumentBlobService.class);
    }

    public static DocumentEnrichmentService enrichment() {
        return Framework.getService(DocumentEnrichmentService.class);
    }

    public static DocumentValidationService validation() {
        return Framework.getService(DocumentValidationService.class);
    }

    public static RepositoryManager repositories() {
        return Framework.getService(RepositoryManager.class);
    }

    public static TaskService tasks() {
        return Framework.getService(TaskService.class);
    }

    public static EventService events() {
        return Framework.getService(EventService.class);
    }

    public static DocumentEventRaiserService eventRaisers() {
        return Framework.getService(DocumentEventRaiserService.class);
    }

    public static DocumentEventSenderService documentEvents() {
        return Framework.getService(DocumentEventSenderService.class);
    }

    public static CoreSession systemSession(String repositoryName) {
        return CoreInstance.getCoreSessionSystem(repositoryName);
    }

    public static String property(String name, String defaultValue) {
        return Framework.getProperty(name, defaultValue);
    }

    public static MetricRegistry metrics() {
        return Metrics.REGISTRY;
    }

    public static MapRegistry extensionRegistry(String component, String point) {
        return Framework.getRuntime()
                        .getComponentManager()
                        .<MapRegistry> getExtensionPointRegistry(component, point)
                        .orElseThrow(() -> new IllegalArgumentException(
                                String.format("Unknown registry for extension point '%s--%s'", component, point)));
    }
}
