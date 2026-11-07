/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.runtime.springboot.actuator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.springboot.config.OpenArchRuntimeSpringbootAutoConfiguration;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.health.contributor.HealthIndicator;

@ExtendWith(MockitoExtension.class)
public class HealthIndicatorTest {

    @Mock
    ApplicationAvailability availability;

    private ApplicationContextRunner runner(String mode) {
        return new ApplicationContextRunner().withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(ApplicationAvailability.class, () -> availability)
                .withBean(PrincipalFactory.class, () -> name -> () -> name);
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    public void testHealthCheckIndicatorUp(String mode) {

        when(availability.getReadinessState()).thenReturn(ReadinessState.ACCEPTING_TRAFFIC);

        runner(mode).run(context -> {
            Health health = context.getBean("openArchApplicationHealthIndicator", HealthIndicator.class).health();
            assertEquals(Status.UP, health.getStatus());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    public void testHealthCheckIndicatorDown(String mode) {

        when(availability.getReadinessState()).thenReturn(ReadinessState.REFUSING_TRAFFIC);

        runner(mode).run(context -> {
            Health health = context.getBean("openArchApplicationHealthIndicator", HealthIndicator.class).health();
            assertEquals(Status.DOWN, health.getStatus());
        });
    }

}
