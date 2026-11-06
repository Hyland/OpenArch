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
package com.hyland.openarch.ecm.core.cache;

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.model.Component;
import com.hyland.openarch.runtime.metrics.MetricsService;
import com.hyland.openarch.runtime.pubsub.PubSubService;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

/** Provides runtime access for the legacy cache component. */
public final class LegacyCacheRuntimeServices {

    private static class Metrics {
        private static final MetricRegistry REGISTRY = SharedMetricRegistries.getOrCreate(MetricsService.class.getName());
    }

    private LegacyCacheRuntimeServices() {
    }

    public static MapRegistry getCacheRegistry() {
        return Framework.getRuntime().getComponentManager()
                .<MapRegistry> getExtensionPointRegistry("com.hyland.openarch.ecm.core.cache.CacheService",
                        CacheServiceImpl.XP_CACHES)
                .orElseThrow(() -> new IllegalStateException("No cache registry"));
    }

    public static ClusterService getClusterService() {
        return Framework.getService(ClusterService.class);
    }

    public static PubSubService getPubSubService() {
        return Framework.getService(PubSubService.class);
    }

    public static MetricRegistry metrics() {
        return Metrics.REGISTRY;
    }

    public static int getApplicationStartedOrder(int defaultOrder) {
        Component repository = Framework.getRuntime().getComponent(RepositoryManager.REPOSITORY_COMPONENT_NAME);
        return repository == null ? defaultOrder : repository.getApplicationStartedOrder() - 5;
    }
}
