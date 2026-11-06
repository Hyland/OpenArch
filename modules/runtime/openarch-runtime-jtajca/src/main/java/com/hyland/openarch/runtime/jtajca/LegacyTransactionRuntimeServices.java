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
package com.hyland.openarch.runtime.jtajca;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.metrics.MetricsService;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

/** Provides property lookup for the legacy transaction-manager bootstrap. */
public final class LegacyTransactionRuntimeServices {

    private LegacyTransactionRuntimeServices() {
    }

    public static String getProperty(String name, String defaultValue) {
        return Framework.getProperty(name, defaultValue);
    }

    public static MetricRegistry getMetricRegistry() {
        return SharedMetricRegistries.getOrCreate(MetricsService.class.getName());
    }
}
