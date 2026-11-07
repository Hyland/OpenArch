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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.metrics.MetricsConfigurationDescriptor.InstrumentDescriptor;
import com.hyland.openarch.runtime.metrics.config.MetricsServiceAutoConfiguration;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

class NativeMetricsServiceTest {

    @Test
    void productionUsesSpringConfigurationWithoutComponentRuntimeArtifacts() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                assertThat(Files.readString(file)).as("Component runtime reference in %s", file)
                        .doesNotContain("Framework", "DefaultComponent", "XRegistry", "XNode");
            }
        }
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        var componentResources = Path.of("src/main/resources/OSGI-INF");
        if (Files.exists(componentResources)) {
            try (var files = Files.walk(componentResources)) {
                assertThat(files.noneMatch(Files::isRegularFile)).isTrue();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void contextsOwnIndependentInstanceCountersWithoutRuntimeOrSharedRegistry(String mode) {
        var runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MetricsServiceAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=" + mode);
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.run(first -> {
                assertThat(first).hasNotFailed();
                var registry = first.getBean(MetricRegistry.class);
                assertThat(registry.counter(MetricName.build("nuxeo.instance-up")).getCount()).isEqualTo(1);
                runner.run(second -> {
                    assertThat(second).hasNotFailed();
                    assertThat(second.getBean(MetricRegistry.class)).isNotSameAs(registry);
                    assertThat(second.getBean(MetricRegistry.class)
                            .counter(MetricName.build("nuxeo.instance-up")).getCount()).isEqualTo(1);
                });
                assertThat(registry.counter(MetricName.build("nuxeo.instance-up")).getCount()).isEqualTo(1);
            });
            shared.verifyNoInteractions();
        }
    }

    @Test
    void repeatedLifecycleOwnsOnlyItsInstrumentationAndRetainsOtherJvmGauges() {
        var registry = new MetricRegistry();
        Gauge<Integer> supplied = () -> 42;
        registry.register(MetricName.build("jvm.custom"), supplied);
        var reporter = mock(MetricsReporter.class);
        var service = new MetricsServiceImpl(registry, configuration(), () -> List.of(reporter), name -> null);
        service.start();
        service.start();
        assertThat(registry.getNames()).anySatisfy(name -> assertThat(name.getKey()).startsWith("jvm.memory."));
        service.stop();
        service.stop();
        verify(reporter, times(1)).start(any(), any(), any());
        verify(reporter, times(1)).stop();
        assertThat(registry.getNames()).containsOnly(MetricName.build("jvm.custom"), MetricName.build("nuxeo.instance-up"));
        assertThat(registry.getGauges().get(MetricName.build("jvm.custom"))).isSameAs(supplied);
        assertThat(registry.counter(MetricName.build("nuxeo.instance-up")).getCount()).isZero();
    }

    @Test
    void failedReporterStartupCleansPartialReportersInstrumentationAndInstanceCounter() {
        var registry = new MetricRegistry();
        var first = mock(MetricsReporter.class);
        var failing = mock(MetricsReporter.class);
        var failure = new IllegalStateException("reporter failed");
        doThrow(failure).when(failing).start(any(), any(), any());
        var service = new MetricsServiceImpl(registry, configuration(), () -> List.of(first, failing), name -> null);
        assertThatThrownBy(service::start).isSameAs(failure);
        verify(first).stop();
        verify(failing).stop();
        assertThat(registry.getNames()).containsOnly(MetricName.build("nuxeo.instance-up"));
        assertThat(registry.counter(MetricName.build("nuxeo.instance-up")).getCount()).isZero();
    }

    @Test
    void failedReporterStopStillClosesOthersAndRemovesOwnedInstrumentation() {
        var registry = new MetricRegistry();
        var first = mock(MetricsReporter.class);
        var failing = mock(MetricsReporter.class);
        var failure = new IllegalStateException("reporter stop failed");
        doThrow(failure).when(failing).stop();
        var service = new MetricsServiceImpl(registry, configuration(), () -> List.of(first, failing), name -> null);
        service.start();
        assertThatThrownBy(service::stop).isSameAs(failure);
        verify(first).stop();
        assertThat(registry.getNames()).containsOnly(MetricName.build("nuxeo.instance-up"));
        assertThat(registry.counter(MetricName.build("nuxeo.instance-up")).getCount()).isZero();
    }

    private MetricsConfigurationDescriptor configuration() {
        return new MetricsConfigurationDescriptor(true, List.of(new InstrumentDescriptor("jvm", true)),
                List.of(), List.of(), List.of());
    }
}
