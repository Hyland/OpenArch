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
package com.hyland.openarch.runtime.metrics;

import java.util.List;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.model.DefaultComponent;

import io.dropwizard.metrics5.SharedMetricRegistries;

/** Legacy XML/shared-registry ownership; native applications construct the plain service directly. */
public class MetricsServiceComponent extends DefaultComponent implements MetricsService {

    private MetricsServiceImpl service;

    @Override
    public void activate() {
        SharedMetricRegistries.getOrCreate(MetricsService.class.getName());
    }

    @Override
    public void deactivate() {
        SharedMetricRegistries.remove(MetricsService.class.getName());
    }

    @Override
    public void start() {
        var config = this.<MetricsConfigurationDescriptor>getRegistryContribution("configuration").orElse(null);
        service = new MetricsServiceImpl(SharedMetricRegistries.getOrCreate(MetricsService.class.getName()),
                config, () -> {
                    List<MetricsReporterDescriptor> descriptors = getRegistryContributions("reporter");
                    return descriptors.stream().map(MetricsReporterDescriptor::newInstance).toList();
                }, Framework::getProperty);
        service.start();
    }

    @Override
    public void stop() {
        if (service != null) {
            try {
                service.stop();
            } finally {
                service = null;
            }
        }
    }

    @Override
    public void startReporters() {
        service.startReporters();
    }

    @Override
    public void stopReporters() {
        service.stopReporters();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : super.getAdapter(adapter);
    }
}
