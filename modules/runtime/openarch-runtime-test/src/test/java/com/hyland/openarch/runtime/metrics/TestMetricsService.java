/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mockStatic;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.metrics.MetricsConfigurationDescriptor.InstrumentDescriptor;
import com.hyland.openarch.runtime.metrics.config.MetricsServiceAutoConfiguration;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricAttribute;

/**
 * @since 11.1
 */
public class TestMetricsService {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Settings.class)
            .withConfiguration(AutoConfigurations.of(MetricsServiceAutoConfiguration.class));

    @Test
    public void testService() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.run(context -> {
                var service = context.getBean(MetricsService.class);
                var reporter = context.getBean(MockReporter.class);
                service.stopReporters();
                service.startReporters();
                service.stopReporters();
                service.startReporters();
                assertEquals(3, reporter.getStarts());
                assertEquals(2, reporter.getStops());
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    public void testMockReporter() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.run(context -> {
                var reporter = context.getBean(MockReporter.class);
                assertNotNull(reporter.getFilterForTesting());
                assertEquals(42, reporter.getPollIntervalForTesting());
                assertEquals(Map.of("foo", "bar"), reporter.getOptions());
                assertEquals(Set.of(MetricAttribute.SUM, MetricAttribute.P999, MetricAttribute.P99, MetricAttribute.P95,
                        MetricAttribute.M15_RATE, MetricAttribute.M5_RATE, MetricAttribute.MEAN_RATE),
                        reporter.getDeniedExpansions());
                assertTrue(reporter.getFilterForTesting().matches(MetricName.build("nuxeo.cache.default-cache.hits"), null));
                assertFalse(reporter.getFilterForTesting().matches(MetricName.build("nuxeo.cache.other-cache.hits"), null));
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    public void testFilterMetrics() {
        List<String> metrics = Arrays.asList("nuxeo.directories.continent.cache.hits", //
                "nuxeo.directories.continent.cache.invalidations", //
                "nuxeo.directories.continent.cache.misses", //
                "nuxeo.directories.continent.cache.size", //
                "nuxeo.directories.digestauth.cache.hits", //
                "nuxeo.directories.digestauth.cache.invalidations", //
                "nuxeo.directories.digestauth.cache.misses", //
                "nuxeo.directories.digestauth.cache.size", //
                "nuxeo.cache.vocab-WorkflowType-cache-without-references.invalidate-all-counter", //
                "nuxeo.cache.vocab-WorkflowType-cache-without-references.read-counter", //
                "nuxeo.cache.vocab-WorkflowType-cache-without-references.read-hit-counter", //
                "nuxeo.cache.vocab-WorkflowType-cache-without-references.read-hit-ratio", //
                "nuxeo.cache.vocab-WorkflowType-cache-without-references.read-miss-counter", //
                "nuxeo.opensearch.service.bulkIndex", //
                "nuxeo.opensearch.service.delete", //
                "nuxeo.opensearch.service.fetch", //
                "nuxeo.opensearch.service.index", //
                "nuxeo.opensearch.service.scroll", //
                "nuxeo.opensearch.service.search");

        List<String> expectedMetrics = Arrays.asList("nuxeo.opensearch.service.bulkIndex", //
                "nuxeo.opensearch.service.delete", //
                "nuxeo.opensearch.service.fetch", //
                "nuxeo.opensearch.service.index", //
                "nuxeo.opensearch.service.scroll", //
                "nuxeo.opensearch.service.search");
        assertNotEquals(expectedMetrics.size(), metrics.size());

        try (var legacy = mockStatic(Framework.class)) {
            runner.run(context -> {
                var reporter = context.getBean(MockReporter.class);
                assertNotNull(reporter.getFilterForTesting());
                List<String> filteredMetrics = metrics.stream()
                        .filter(name -> reporter.getFilterForTesting().matches(MetricName.build(name), null)).toList();
                assertEquals(expectedMetrics, filteredMetrics);
            });
            legacy.verifyNoInteractions();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Settings {
        @Bean
        MetricsConfigurationDescriptor configuration(Environment environment) {
            return new MetricsConfigurationDescriptor(true,
                    List.of(new InstrumentDescriptor("jvm",
                            environment.getProperty("metrics.jvm.enabled", Boolean.class, false))),
                    List.of("nuxeo.cache.default-cache.", "nuxeo.opensearch.service"),
                    List.of("nuxeo.cache", "nuxeo.directories", "nuxeo.ActionService"),
                    List.of("sum", "p999", "p99", "p95", "m15_rate", "m5_rate", "mean_rate"));
        }

        @Bean
        MockReporter mockReporter() {
            var reporter = new MockReporter();
            reporter.init(42, Map.of("foo", "bar"));
            return reporter;
        }
    }
}
