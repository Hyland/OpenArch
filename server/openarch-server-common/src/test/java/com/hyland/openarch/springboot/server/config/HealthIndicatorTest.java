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
package com.hyland.openarch.springboot.server.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.actuate.autoconfigure.endpoint.EndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.endpoint.web.WebEndpointAutoConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementContextAutoConfiguration;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.LivenessState;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.AvailabilityProbesAutoConfiguration;
import org.springframework.boot.health.autoconfigure.actuate.endpoint.HealthEndpointAutoConfiguration;
import org.springframework.boot.health.autoconfigure.application.AvailabilityHealthContributorAutoConfiguration;
import org.springframework.boot.health.autoconfigure.contributor.HealthContributorAutoConfiguration;
import org.springframework.boot.health.autoconfigure.registry.HealthContributorRegistryAutoConfiguration;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

@ExtendWith(MockitoExtension.class)
public class HealthIndicatorTest {

    @Mock
    ApplicationAvailability availability;

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ServerHealthAutoConfiguration.class))
                .withBean(ApplicationAvailability.class, () -> availability);
    }

    @Test
    public void testHealthCheckIndicatorUp() {

        when(availability.getReadinessState()).thenReturn(ReadinessState.ACCEPTING_TRAFFIC);

        runner().run(context -> {
            Health health = context.getBean("openArchApplicationHealthIndicator", HealthIndicator.class).health();
            assertEquals(Status.UP, health.getStatus());
        });
    }

    @Test
    public void testHealthCheckIndicatorDown() {

        when(availability.getReadinessState()).thenReturn(ReadinessState.REFUSING_TRAFFIC);

        runner().run(context -> {
            Health health = context.getBean("openArchApplicationHealthIndicator", HealthIndicator.class).health();
            assertEquals(Status.DOWN, health.getStatus());
        });
    }

    @Test
    void retainsHealthComponentAndProbeEndpointsAcrossReadinessChanges() {
        when(availability.getReadinessState()).thenReturn(ReadinessState.ACCEPTING_TRAFFIC);
        when(availability.getLivenessState()).thenReturn(LivenessState.CORRECT);

        new WebApplicationContextRunner()
                .withUserConfiguration(EndpointConfiguration.class)
                .withConfiguration(AutoConfigurations.of(ServerHealthAutoConfiguration.class,
                        EndpointAutoConfiguration.class, WebEndpointAutoConfiguration.class,
                        HealthContributorAutoConfiguration.class, HealthContributorRegistryAutoConfiguration.class,
                        HealthEndpointAutoConfiguration.class, AvailabilityHealthContributorAutoConfiguration.class,
                        AvailabilityProbesAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
                        ManagementContextAutoConfiguration.class))
                .withBean(ApplicationAvailability.class, () -> availability)
                .withPropertyValues("management.endpoint.health.show-details=always",
                        "management.endpoint.health.probes.enabled=true")
                .run(context -> {
                    var mvc = MockMvcBuilders.webAppContextSetup(context).build();
                    mvc.perform(get("/actuator/health")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.components.openArchApplication.status").value("UP"));
                    mvc.perform(get("/actuator/health/openArchApplication")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.status").value("UP"));
                    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.status").value("UP"));

                    when(availability.getReadinessState()).thenReturn(ReadinessState.REFUSING_TRAFFIC);
                    mvc.perform(get("/actuator/health")).andExpect(status().isServiceUnavailable())
                            .andExpect(jsonPath("$.components.openArchApplication.status").value("DOWN"));
                    mvc.perform(get("/actuator/health/openArchApplication"))
                            .andExpect(status().isServiceUnavailable())
                            .andExpect(jsonPath("$.status").value("DOWN"));
                    mvc.perform(get("/actuator/health/readiness")).andExpect(status().isServiceUnavailable())
                            .andExpect(jsonPath("$.status").value("OUT_OF_SERVICE"));
                    mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.status").value("UP"));
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class EndpointConfiguration {
    }

}
