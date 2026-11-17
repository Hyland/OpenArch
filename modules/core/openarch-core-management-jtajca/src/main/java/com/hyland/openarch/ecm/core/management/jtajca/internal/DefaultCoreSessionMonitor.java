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

import com.hyland.openarch.common.utils.ExceptionUtils;
import java.util.Objects;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.management.jtajca.CoreSessionMonitor;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;

public class DefaultCoreSessionMonitor implements CoreSessionMonitor {

    private boolean started;

    // @since 5.7.2
    private final MetricRegistry registry;

    protected MetricName sessionGauge;

    private final CoreSessionService sessions;

    private final MBeanExporter exporter;

    private SpringJmxRegistration registration;

    private Metric ownedGauge;

    public DefaultCoreSessionMonitor(CoreSessionService sessions, MetricRegistry registry, MBeanExporter exporter) {
        this.sessions = Objects.requireNonNull(sessions);
        this.registry = Objects.requireNonNull(registry);
        this.exporter = exporter;
    }

    @Override
    public int getCount() {
        return sessions.getNumberOfOpenCoreSessions();
    }

    @Override
    public String[] getInfos() {
        return new String[0];
    }

    @Override
    public void install() {
        start();
    }

    @PostConstruct
    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        ExceptionUtils.runWithCleanup(() -> {
            if (exporter != null) {
                registration = new SpringJmxRegistration(exporter, CoreSessionMonitor.class, this, "default");
            }
            sessionGauge = MetricRegistry.name("nuxeo.repositories.sessions");
            ownedGauge = (Gauge<Integer>) this::getCount;
            registry.register(sessionGauge, ownedGauge);
        }, this::stop);
    }

    @Override
    public void uninstall() {
        stop();
    }

    @PreDestroy
    public synchronized void stop() {
        if (!started) {
            return;
        }
        started = false;
        try {
            ExceptionUtils.runAll(() -> {
                if (registration != null) {
                    registration.close();
                }
            }, () -> registry.removeMatching((name, metric) -> name.equals(sessionGauge) && metric == ownedGauge));
        } finally {
            registration = null;
            sessionGauge = null;
            ownedGauge = null;
        }
    }

}
