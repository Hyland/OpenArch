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
package com.hyland.openarch.ecm.core.management.jtajca.internal;

import java.util.ArrayList;
import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.ecm.core.repository.RepositoryService;

import io.dropwizard.metrics5.MetricRegistry;

public final class RepositoryPoolMonitoring {

    private final RepositoryService repositories;

    private final MetricRegistry metrics;

    private final MBeanExporter exporter;

    private final List<ObjectPoolMonitor> monitors = new ArrayList<>();

    public RepositoryPoolMonitoring(RepositoryService repositories, MetricRegistry metrics, MBeanExporter exporter) {
        this.repositories = repositories;
        this.metrics = metrics;
        this.exporter = exporter;
    }

    @PostConstruct
    public void start() {
        if (!monitors.isEmpty()) {
            return;
        }
        try {
            for (var name : repositories.getRepositoryNames()) {
                var monitor = new ObjectPoolMonitor("repository/" + name, repositories.getPool(), name, metrics, exporter);
                monitors.add(monitor);
                monitor.install();
            }
        } catch (RuntimeException | Error failure) {
            try {
                stop();
            } catch (RuntimeException | Error cleanupFailure) {
                if (failure != cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    @PreDestroy
    public void stop() {
        Throwable failure = null;
        for (int i = monitors.size() - 1; i >= 0; i--) {
            try {
                monitors.get(i).uninstall();
            } catch (RuntimeException | Error e) {
                if (failure == null) {
                    failure = e;
                } else if (failure != e) {
                    failure.addSuppressed(e);
                }
            }
        }
        monitors.clear();
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
