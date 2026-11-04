/*
 * (C) Copyright 2013-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.management.jtajca.internal;

import java.util.Objects;

import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;
import com.hyland.openarch.ecm.core.management.jtajca.CoreSessionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.internal.DefaultMonitorComponent.ServerInstance;
import com.hyland.openarch.runtime.metrics.MetricsService;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;
import io.dropwizard.metrics5.jvm.JmxAttributeGauge;

public class DefaultCoreSessionMonitor implements CoreSessionMonitor {

    // @since 5.7.2
    protected final MetricRegistry registry;

    protected MetricName sessionGauge;

    private final CoreSessionService sessions;

    private final MBeanExporter exporter;

    private SpringJmxRegistration registration;

    private Metric ownedGauge;

    public DefaultCoreSessionMonitor() {
        registry = SharedMetricRegistries.getOrCreate(MetricsService.class.getName());
        sessions = null;
        exporter = null;
    }

    public DefaultCoreSessionMonitor(CoreSessionService sessions, MetricRegistry registry, MBeanExporter exporter) {
        this.sessions = Objects.requireNonNull(sessions);
        this.registry = Objects.requireNonNull(registry);
        this.exporter = Objects.requireNonNull(exporter);
    }

    @Override
    public int getCount() {
        CoreSessionService service = sessions == null ? LegacyCoreApiRuntimeServices.coreSessions() : sessions;
        return service.getNumberOfOpenCoreSessions();
    }

    @Override
    public String[] getInfos() {
        return new String[0];
    }

    protected ServerInstance self;

    @Override
    public void install() {
        if (exporter != null) {
            registration = new SpringJmxRegistration(exporter, CoreSessionMonitor.class, this, "default");
            sessionGauge = MetricRegistry.name("nuxeo.repositories.sessions");
            try {
                ownedGauge = (Gauge<Integer>) this::getCount;
                registry.register(sessionGauge, ownedGauge);
            } catch (RuntimeException | Error failure) {
                try {
                    registration.close();
                } catch (RuntimeException | Error cleanupFailure) {
                    if (failure != cleanupFailure) {
                        failure.addSuppressed(cleanupFailure);
                    }
                }
                throw failure;
            }
            return;
        }
        self = DefaultMonitorComponent.bind(CoreSessionMonitor.class, this);
        sessionGauge = MetricRegistry.name("nuxeo.repositories.sessions");
        registry.register(sessionGauge, new JmxAttributeGauge(self.name, "Count"));
    }

    @Override
    public void uninstall() {
        if (exporter != null) {
            try {
                if (registration != null) {
                    registration.close();
                }
            } finally {
                registry.removeMatching((name, metric) -> name.equals(sessionGauge) && metric == ownedGauge);
                ownedGauge = null;
            }
            return;
        }
        DefaultMonitorComponent.unbind(self);
        registry.remove(sessionGauge);
        self = null;
    }

}
