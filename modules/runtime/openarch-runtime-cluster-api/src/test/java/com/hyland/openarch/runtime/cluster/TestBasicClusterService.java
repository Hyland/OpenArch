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
package com.hyland.openarch.runtime.cluster;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;

/**
 * Unit tests for the {@link BasicClusterService}.
 */
public class TestBasicClusterService {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ClusterNodeAutoConfiguration.class));

    private ApplicationContextRunner enabled() {
        return runner.withPropertyValues("repository.clustering.enabled=true", "repository.clustering.id=123");
    }

    private void check(ApplicationContextRunner configuration, Consumer<ClusterService> assertions) {
        try (var legacy = mockStatic(Framework.class)) {
            configuration.run(context -> {
                assertThat(context).hasNotFailed();
                assertions.accept(context.getBean(ClusterService.class));
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    public void testNothing() {
        check(runner, service -> {
            assertFalse(service.isEnabled());
            assertNotNull(service.getNodeId());
        });
    }

    @Test
    public void testClusterNodeId() {
        check(enabled(), service -> {
            assertTrue(service.isEnabled());
            assertEquals("123", service.getNodeId());
        });
    }

    @Test
    public void testDisable() {
        check(runner.withPropertyValues("repository.clustering.enabled=false"), service -> {
            assertFalse(service.isEnabled());
            assertNotNull(service.getNodeId());
        });
    }

    @Test
    public void testClusterNodeBlank() {
        check(runner.withPropertyValues("repository.clustering.enabled="), service -> assertFalse(service.isEnabled()));
    }

    @Test
    public void testLegacyComponentReadsRepositoryClusterProperties() {
        try (var legacy = mockStatic(Framework.class)) {
            legacy.when(() -> Framework.isBooleanPropertyTrue("repository.clustering.enabled")).thenReturn(true);
            legacy.when(() -> Framework.getProperty("repository.clustering.id")).thenReturn(" legacy-node ");

            var component = new LegacyBasicClusterServiceComponent();
            component.start();
            var service = component.getAdapter(ClusterService.class);

            assertTrue(service.isEnabled());
            assertEquals("legacy-node", service.getNodeId());
        }
    }

    @Test
    public void testUpdateCachesStatusPerNodeIsIgnored() {
        check(enabled(), service -> {
            service.updateCachesStatusPerNode("node1", 123L);
            assertTrue(service.getCachesStatusPerNode().isEmpty());
            assertNull(service.getCachesStatusPerNode().get("node1"));
        });
    }

    @Test
    public void testGetCachesStatusPerNodeReturnsEmptyMap() {
        check(runner, service -> assertTrue(service.getCachesStatusPerNode().isEmpty()));
    }

    @Test
    public void testRunAtomicallyExecutesRunnable() {
        check(enabled(), service -> {
            AtomicBoolean executed = new AtomicBoolean(false);
            service.runAtomically("some-key", Duration.ofSeconds(5), Duration.ofMillis(100), () -> executed.set(true));
            assertTrue(executed.get());
        });
    }
}
