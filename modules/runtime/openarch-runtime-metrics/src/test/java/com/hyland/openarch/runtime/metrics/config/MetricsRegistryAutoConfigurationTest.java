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
package com.hyland.openarch.runtime.metrics.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.metrics.MetricsService;

import io.dropwizard.metrics5.MetricRegistry;

class MetricsRegistryAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(MetricsRegistryAutoConfiguration.class));

    @Test
    void moduleDiscoversReceivingMetricsInCompatibilityMode() throws Exception {
        assertThat(Files.readAllLines(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .containsExactly(MetricsRegistryAutoConfiguration.class.getName(),
                        MetricsServiceAutoConfiguration.class.getName());
        runner.withConfiguration(AutoConfigurations.of(MetricsServiceAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
                    assertThat(context).hasNotFailed()
                            .hasSingleBean(MetricRegistry.class).hasSingleBean(MetricsService.class);
                    assertThat(context.getBean("dropwizardMetricRegistry"))
                            .isSameAs(context.getBean(MetricRegistry.class));
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void isolatesRegistriesBetweenContexts(String mode) {
        var receiving = runner.withPropertyValues("openarch.runtime.mode=" + mode);
        receiving.run(first -> {
            MetricRegistry registry = first.getBean(MetricRegistry.class);
            registry.counter("example").inc();
            receiving.run(second -> {
                assertThat(second).hasSingleBean(MetricRegistry.class);
                assertThat(second.getBean(MetricRegistry.class)).isNotSameAs(registry);
                assertThat(second.getBean(MetricRegistry.class).counter("example").getCount()).isZero();
            });
            assertThat(registry.counter("example").getCount()).isEqualTo(1);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void reusesAnApplicationSuppliedRegistry(String mode) {
        var registry = new MetricRegistry();
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(MetricRegistry.class, () -> registry).run(context -> {
            assertThat(context).hasSingleBean(MetricRegistry.class);
            assertThat(context.getBean(MetricRegistry.class)).isSameAs(registry);
        });
    }
}
