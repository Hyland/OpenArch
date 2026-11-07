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
package com.hyland.openarch.ecm.core.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.cache.config.CacheServiceAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.BasicClusterService;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.pubsub.PubSubService;
import com.hyland.openarch.runtime.pubsub.PubSubServiceImpl;
import io.dropwizard.metrics5.MetricRegistry;

class LegacyCacheOwnershipTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CacheServiceAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void initializesOnFirstConsumerAndOwnsBackendMetricsAndInvalidationShutdown() {
        var node = new BasicClusterService(true, "compatibility");
        node.start();
        var bus = new PubSubServiceImpl();
        bus.start();
        var metrics = new MetricRegistry();
        var owner = new AtomicReference<CacheServiceImpl>();
        try (bus; var framework = mockStatic(Framework.class)) {
            runner.withBean(ClusterService.class, () -> node)
                    .withBean(PubSubService.class, () -> bus, definition -> definition.setDestroyMethodName(""))
                    .withBean(MetricRegistry.class, () -> metrics)
                    .withBean(CacheConfiguration.class, () -> new CacheConfiguration("contributed", 3, Map.of()))
                    .run(context -> {
                        assertThat(context).hasNotFailed().hasSingleBean(CacheService.class);
                        assertThat(metrics.getMetrics()).isEmpty();
                        owner.set(context.getBean(CacheServiceImpl.class));
                        assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(owner.get());
                        context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                        var cache = owner.get().getCache("contributed");
                        cache.put("key", "value");
                        bus.publish(CacheServiceImpl.CACHE_INVAL_PUBSUB_TOPIC, "other:contributed/key");
                        assertThat(cache.get("key")).isNull();
                        assertThat(metrics.getMetrics()).isNotEmpty();
                        framework.verifyNoInteractions();
                    });
            assertThat(metrics.getMetrics()).isEmpty();
            assertThat(owner.get().getCache("contributed")).isNull();
            bus.publish(CacheServiceImpl.CACHE_INVAL_PUBSUB_TOPIC, "other:contributed/key");
        }
    }

    @Test
    void bindsApplicationOverridesWithoutDefaultStartupOrDependencies() {
        var supplied = mock(CacheService.class);
        runner.withBean(CacheService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(CacheService.class)
                    .doesNotHaveBean(ApplicationRunner.class).doesNotHaveBean(CacheServiceImpl.class);
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
    }
}
