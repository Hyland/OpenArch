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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.FilteredClassLoader;

import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;

class ClusterNodeAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ClusterNodeAutoConfiguration.class));

    @Test
    void createsADisabledCommunityNodeByDefaultWithoutFramework() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(ClusterService.class);
            var service = context.getBean(ClusterService.class);
            assertThat(service.isEnabled()).isFalse();
            assertThat(Long.parseLong(service.getNodeId())).isNotNegative();
            var called = new AtomicBoolean();
            service.runAtomically("key", Duration.ofSeconds(1), Duration.ofMillis(1), () -> called.set(true));
            assertThat(called).isTrue();
        });
    }

    @Test
    void startsWithoutFrameworkOnTheContextClassLoader() {
        runner.withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.runtime.api")).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ClusterService.class);
            assertThatExceptionOfType(ClassNotFoundException.class)
                    .isThrownBy(() -> context.getClassLoader().loadClass("com.hyland.openarch.runtime.api.Framework"));
            ClusterService service = context.getBean(ClusterService.class);
            assertThat(service.isEnabled()).isFalse();
            var called = new AtomicBoolean();
            service.runAtomically("key", Duration.ofSeconds(1), Duration.ofMillis(1), () -> called.set(true));
            assertThat(called).isTrue();
        });
    }

    @Test
    void bindsExistingPropertyNamesAndNormalizesTheNodeId() {
        runner.withPropertyValues("repository.clustering.enabled=true", "repository.clustering.id= node-1 ")
              .run(context -> {
                  assertThat(context.getBean(ClusterService.class).isEnabled()).isTrue();
                  assertThat(context.getBean(ClusterService.class).getNodeId()).isEqualTo("node-1");
              });
    }

    @Test
    void rejectsNodeIdsThatCannotBeUsedAsBrokerDiscriminators() {
        runner.withPropertyValues("repository.clustering.id=node:invalid").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("repository.clustering");
        });
    }

    @Test
    void preservesAnApplicationSuppliedNodeService() {
        ClusterService supplied = mock(ClusterService.class);
        runner.withBean(ClusterService.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(ClusterService.class);
            assertThat(context.getBean(ClusterService.class)).isSameAs(supplied);
        });
    }

    @Test
    void defersCompatibilityNodeCreationInLegacyMode() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ClusterService.class);
            assertThat(context.getSourceApplicationContext().getBeanFactory().containsSingleton("legacyBasicClusterService"))
                    .isFalse();
        });
    }
}
