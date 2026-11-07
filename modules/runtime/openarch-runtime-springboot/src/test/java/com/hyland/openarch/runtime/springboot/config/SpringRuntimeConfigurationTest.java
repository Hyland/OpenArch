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
package com.hyland.openarch.runtime.springboot.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

class SpringRuntimeConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> {
                context.getEnvironment().getPropertySources()
                        .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                context.getEnvironment().getPropertySources()
                        .remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
            })
            .withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
            .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
            .withBean(PrincipalFactory.class, () -> name -> () -> name);

    @Test
    void springOwnsReadinessWithoutRuntimeEngineOrModeSelection() {
        runner.withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.runtime.api.Framework",
                "com.hyland.openarch.runtime.model")).run(context -> {
            assertThat(context).hasNotFailed().hasBean("openArchApplicationHealthIndicator")
                    .hasSingleBean(MetricRegistry.class).doesNotHaveBean("openArchRuntimeApplication")
                    .doesNotHaveBean("springRuntimeServiceProvider");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy", "unknown", "NATIVE", "" })
    void rejectsRemovedRuntimeModeRatherThanSilentlyChangingBehavior(String value) {
        runner.withPropertyValues("openarch.runtime.mode=" + value).run(context -> {
            assertThat(context).hasFailed().getFailure().hasRootCauseMessage(
                    "openarch.runtime.mode is no longer supported; remove it. Spring is the only runtime.");
        });
    }

    @Test
    void metricsAreOwnedByTheReceivingContext() {
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.run(context -> assertThat(context).hasNotFailed().hasSingleBean(MetricRegistry.class));
            shared.verifyNoInteractions();
        }
    }
}
