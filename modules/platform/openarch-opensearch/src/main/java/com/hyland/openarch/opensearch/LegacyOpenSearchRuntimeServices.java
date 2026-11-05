/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/) and others.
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
package com.hyland.openarch.opensearch;

import java.util.function.Function;

import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.metrics.MetricsService;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

/** Provides runtime-backed services and properties for legacy OpenSearch paths. */
public final class LegacyOpenSearchRuntimeServices {

    private LegacyOpenSearchRuntimeServices() {
    }

    public static <T> T getService(Class<T> serviceType) {
        return Framework.getService(serviceType);
    }

    public static String getProperty(String name) {
        return Framework.getProperty(name);
    }

    public static String expandVariables(String value) {
        return Framework.expandVars(value);
    }

    public static boolean isTestModeSet() {
        return Framework.isTestModeSet();
    }

    public static int getRepositoryComponentStartedOrder() {
        return Framework.getRuntime().getComponent(RepositoryManager.REPOSITORY_COMPONENT_NAME)
                .getApplicationStartedOrder();
    }

    public static CoreSession getCoreSession(String repository) {
        return CoreInstance.getCoreSession(repository);
    }

    public static CoreSession getSystemCoreSession(String repository) {
        return CoreInstance.getCoreSessionSystem(repository);
    }

    public static MetricRegistry getMetricRegistry() {
        return SharedMetricRegistries.getOrCreate(MetricsService.class.getName());
    }

    public static <T> T doPrivileged(CoreSession session, Function<CoreSession, T> operation) {
        return CoreInstance.doPrivileged(session, operation);
    }
}
