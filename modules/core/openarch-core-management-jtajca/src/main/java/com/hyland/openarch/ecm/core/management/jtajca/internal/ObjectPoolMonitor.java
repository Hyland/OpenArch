/*
 * (C) Copyright 2020-2026 Hyland (https://www.hyland.com/).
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

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.pool2.impl.GenericKeyedObjectPool;
import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.ecm.core.management.jtajca.ConnectionPoolMonitor;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;

/**
 * Connection pool monitor for an Apache Commons Pool.
 */
public class ObjectPoolMonitor implements ConnectionPoolMonitor {

    private final MetricRegistry metrics;

    private final MBeanExporter exporter;

    private final Map<MetricName, Metric> ownedGauges = new HashMap<>();

    private SpringJmxRegistration registration;

    protected final String monitorName;

    protected final GenericKeyedObjectPool<String, ?> pool;

    protected final String key;

    protected MetricName countGauge;

    protected MetricName idleGauge;

    protected MetricName killedGauge;

    public ObjectPoolMonitor(String name, GenericKeyedObjectPool<String, ?> pool, String key,
            MetricRegistry metrics, MBeanExporter exporter) {
        monitorName = Objects.requireNonNull(name);
        this.pool = Objects.requireNonNull(pool);
        this.key = Objects.requireNonNull(key);
        this.metrics = Objects.requireNonNull(metrics);
        this.exporter = Objects.requireNonNull(exporter);
    }

    @Override
    public void install() {
        registration = new SpringJmxRegistration(exporter, ConnectionPoolMonitor.class, this, monitorName);
        countGauge = MetricName.build("nuxeo", "repositories", "repository", "connection", "count")
                               .tagged("repository", monitorName);
        idleGauge = MetricName.build("nuxeo", "repositories", "repository", "connection", "idle")
                              .tagged("repository", monitorName);
        killedGauge = MetricName.build("nuxeo", "repositories", "repository", "connection", "killed")
                                .tagged("repository", monitorName);
        try {
            registerGauge(countGauge, (Gauge<Integer>) this::getConnectionCount);
            registerGauge(idleGauge, (Gauge<Integer>) this::getIdleConnectionCount);
            registerGauge(killedGauge, (Gauge<Long>) this::getKilledActiveConnectionCount);
        } catch (RuntimeException | Error failure) {
            try {
                uninstall();
            } catch (RuntimeException | Error cleanupFailure) {
                if (failure != cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    private void registerGauge(MetricName name, Metric gauge) {
        metrics.register(name, gauge);
        ownedGauges.put(name, gauge);
    }

    @Override
    public void uninstall() {
        try {
            if (registration != null) {
                registration.close();
                registration = null;
            }
        } finally {
            metrics.removeMatching((name, metric) -> ownedGauges.get(name) == metric);
            ownedGauges.clear();
        }
    }

    public String getName() {
        return monitorName;
    }

    @Override
    public int getConnectionCount() {
        return pool.getNumActive(key) + pool.getNumIdle(key);
    }

    @Override
    public int getIdleConnectionCount() {
        return pool.getNumIdle(key);
    }

    @Override
    public int getBlockingTimeoutMilliseconds() {
        return (int) pool.getMaxWaitMillis();
    }

    @Override
    public int getIdleTimeoutMinutes() {
        return -1;
    }

    @Override
    public int getActiveTimeoutMinutes() {
        return -1;
    }

    @Override
    public void reset() {
        pool.clear();
    }

    @Override
    public long getKilledActiveConnectionCount() {
        return 0;
    }

    @Override
    public int killActiveTimedoutConnections() {
        return 0;
    }

}
