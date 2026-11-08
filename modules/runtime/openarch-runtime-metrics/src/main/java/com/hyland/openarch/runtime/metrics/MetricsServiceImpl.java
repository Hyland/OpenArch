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
package com.hyland.openarch.runtime.metrics;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.management.MalformedObjectNameException;
import javax.management.ObjectName;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import io.dropwizard.metrics5.Counter;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.MetricSet;
import io.dropwizard.metrics5.jvm.BufferPoolMetricSet;
import io.dropwizard.metrics5.jvm.FileDescriptorRatioGauge;
import io.dropwizard.metrics5.jvm.GarbageCollectorMetricSet;
import io.dropwizard.metrics5.jvm.JmxAttributeGauge;
import io.dropwizard.metrics5.jvm.MemoryUsageGaugeSet;
import io.dropwizard.metrics5.jvm.ThreadStatesGaugeSet;

public class MetricsServiceImpl implements MetricsService {

    private static final Logger log = LogManager.getLogger(MetricsServiceImpl.class);

    protected final MetricRegistry registry;

    protected final Counter instanceUp;

    protected final MetricsConfigurationDescriptor config;

    protected List<MetricsReporter> reporters;

    private final Supplier<List<MetricsReporter>> reporterSource;

    private final Function<String, String> properties;

    private final Map<MetricName, Metric> ownedInstrumentation = new HashMap<>();

    private boolean started;

    public MetricsServiceImpl(MetricRegistry registry, MetricsConfigurationDescriptor config,
            Supplier<List<MetricsReporter>> reporterSource, Function<String, String> properties) {
        this.registry = Objects.requireNonNull(registry);
        this.config = config;
        this.reporterSource = Objects.requireNonNull(reporterSource);
        this.properties = Objects.requireNonNull(properties);
        instanceUp = registry.counter(MetricRegistry.name("nuxeo", "instance-up"));
    }

    @PostConstruct
    public void start() {
        if (started) {
            return;
        }
        instanceUp.inc();
        started = true;
        try {
            startReporters();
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
        if (!started) {
            return;
        }
        try {
            stopReporters();
        } finally {
            instanceUp.dec();
            started = false;
        }
    }

    protected boolean metricEnabled() {
        return config != null && config.isEnabled();
    }

    @Override
    public void startReporters() {
        if (!metricEnabled() || reporters != null) {
            log.debug("Metrics disabled or already started.");
            return;
        }
        log.debug("Starting reporters");
        reporters = new ArrayList<>();
        try {
            updateInstrumentation(config.getInstruments(), true);
            for (var reporter : reporterSource.get()) {
                reporters.add(reporter);
                reporter.start(registry, config, config.getDeniedExpansions());
            }
        } catch (RuntimeException | Error failure) {
            try {
                stopReporters();
            } catch (RuntimeException | Error cleanupFailure) {
                if (failure != cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    @Override
    public void stopReporters() {
        if (reporters == null) {
            log.debug("Metrics disabled or already stopped.");
            return;
        }
        log.debug("Stopping reporters");
        Throwable failure = null;
        for (int i = reporters.size() - 1; i >= 0; i--) {
            try {
                reporters.get(i).stop();
            } catch (RuntimeException | Error e) {
                if (failure == null) {
                    failure = e;
                } else if (failure != e) {
                    failure.addSuppressed(e);
                }
            }
        }
        try {
            registry.removeMatching((name, metric) -> ownedInstrumentation.get(name) == metric);
        } catch (RuntimeException | Error e) {
            if (failure == null) {
                failure = e;
            } else if (failure != e) {
                failure.addSuppressed(e);
            }
        } finally {
            ownedInstrumentation.clear();
            reporters = null;
        }
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    protected void updateInstrumentation(List<MetricsConfigurationDescriptor.InstrumentDescriptor> instruments,
            boolean activate) {
        for (String instrument : instruments.stream()
                                           .filter(MetricsConfigurationDescriptor.InstrumentDescriptor::isEnabled)
                                           .map(MetricsConfigurationDescriptor.InstrumentDescriptor::getId)
                                           .toList()) {
            switch (instrument) {
            case "tomcat":
                instrumentTomcat(activate);
                break;
            case "jvm":
                instrumentJvm(activate);
                break;
            default:
                log.warn("Ignoring unknown instrumentation: {}", instrument);
            }
        }
    }

    private void registerInstrumentation(MetricName name, Metric metric) {
        if (metric instanceof MetricSet set) {
            set.getMetrics().forEach((child, value) -> registerInstrumentation(name.append(child), value));
        } else {
            registry.register(name, metric);
            ownedInstrumentation.put(name, metric);
        }
    }

    protected void registerTomcatGauge(String mbean, String attribute, MetricRegistry registry, String name) {
        try {
            registerInstrumentation(MetricRegistry.name("tomcat", name),
                    new JmxAttributeGauge(new ObjectName(mbean), attribute));
        } catch (MalformedObjectNameException | IllegalArgumentException e) {
            throw new UnsupportedOperationException("Cannot compute object name of " + mbean, e);
        }
    }

    protected void instrumentTomcat(boolean activate) {
        if (activate) {
            // TODO: do not hard code the common datasource
            String pool = "com.hyland.openarch.ecm.core.management.jtajca:type=ConnectionPoolMonitor,name=jdbc/nuxeo";
            String connector = String.format("Catalina:type=ThreadPool,name=\"http-nio-%s-%s\"",
                    property("nuxeo.bind.address", "0.0.0.0"), property("nuxeo.bind.port", "8080"));
            String requestProcessor = String.format("Catalina:type=GlobalRequestProcessor,name=\"http-nio-%s-%s\"",
                    property("nuxeo.bind.address", "0.0.0.0"), property("nuxeo.bind.port", "8080"));
            String manager = "Catalina:type=Manager,host=localhost,context=/nuxeo";
            registerTomcatGauge(pool, "ConnectionCount", registry, "jdbc-numActive");
            registerTomcatGauge(pool, "IdleConnectionCount", registry, "jdbc-numIdle");
            registerTomcatGauge(connector, "currentThreadCount", registry, "currentThreadCount");
            registerTomcatGauge(connector, "currentThreadsBusy", registry, "currentThreadBusy");
            registerTomcatGauge(requestProcessor, "errorCount", registry, "errorCount");
            registerTomcatGauge(requestProcessor, "requestCount", registry, "requestCount");
            registerTomcatGauge(requestProcessor, "processingTime", registry, "processingTime");
            registerTomcatGauge(requestProcessor, "bytesReceived", registry, "bytesReceived");
            registerTomcatGauge(requestProcessor, "bytesSent", registry, "bytesSent");
            registerTomcatGauge(manager, "activeSessions", registry, "activeSessions");
        } else {
            registry.removeMatching((name, metric) -> name.getKey().startsWith("tomcat."));
        }
    }

    private String property(String name, String fallback) {
        String value = properties.apply(name);
        return value == null ? fallback : value;
    }

    protected void instrumentJvm(boolean activate) {
        if (activate) {
            registerInstrumentation(MetricRegistry.name("jvm.memory"), new MemoryUsageGaugeSet());
            registerInstrumentation(MetricRegistry.name("jvm.garbage"), new GarbageCollectorMetricSet());
            registerInstrumentation(MetricRegistry.name("jvm.threads"), new ThreadStatesGaugeSet());
            registerInstrumentation(MetricRegistry.name("jvm.files"), new FileDescriptorRatioGauge());
            registerInstrumentation(MetricRegistry.name("jvm.buffers"),
                    new BufferPoolMetricSet(ManagementFactory.getPlatformMBeanServer()));
        } else {
            registry.removeMatching((name, metric) -> name.getKey().startsWith("jvm."));
        }
    }
}
