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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.cache.config.CacheServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.cache.CacheServiceImpl.CachePubSubInvalidator;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.PubSubService;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;

class CacheServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ClusterNodeAutoConfiguration.class, MetricsRegistryAutoConfiguration.class,
                    PubSubAutoConfiguration.class, CacheServiceAutoConfiguration.class));

    @Test
    void autoConfigurationIsDiscoveredAndCreatesTheCacheService() {
        discoveredAutoConfigurations(CacheServiceAutoConfiguration.class.getName())
                .withConfiguration(AutoConfigurations.of(ClusterNodeAutoConfiguration.class,
                        MetricsRegistryAutoConfiguration.class, PubSubAutoConfiguration.class))
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(CacheService.class));
    }

    @Test
    void bindsExistingDefaultsAndCopiesThemForProgrammaticCaches() {
        runner.withPropertyValues("nuxeo.cache.ttl=7", "nuxeo.cache.maxsize=2", "nuxeo.cache.concurrencylevel=4")
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var service = context.getBean(CacheServiceImpl.class);
                  assertThat(service.getCacheBackendConfiguration("default-cache").getTTL()).isEqualTo(7);
                  service.registerCache("dynamic");
                  Cache cache = service.getCache("dynamic");
                  service.registerCache("dynamic");
                  assertThat(service.getCache("dynamic")).isSameAs(cache);
                  assertThat(service.getCacheBackendConfiguration("dynamic").getTTL()).isEqualTo(7);
                  assertThat(service.getCacheBackendConfiguration("dynamic").getOptions())
                          .containsEntry("maxSize", "2").containsEntry("concurrencyLevel", "4");
                  cache.put("first", "one");
                  cache.put("second", "two");
                  cache.put("third", "three");
                  assertThat(cache.get("third")).isEqualTo("three");
                  assertThat(cache.keySet()).hasSize(2);
              });
    }

    @Test
    void createsCacheAssembly() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ClusterNodeAutoConfiguration.class,
                        MetricsRegistryAutoConfiguration.class, PubSubAutoConfiguration.class,
                        CacheServiceAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(CacheService.class).getCache("default-cache")).isNotNull();
                });
    }

    @Test
    void sendsAndReceivesPeerInvalidationsUsingInjectedServices() {
        runner.withPropertyValues("repository.clustering.enabled=true", "repository.clustering.id=local")
              .withBean(CacheConfiguration.class, () -> new CacheConfiguration("local-cache", 20, Map.of(), false,
                      InMemoryCacheImpl::new))
              .run(context -> {
                  var service = context.getBean(CacheService.class);
                  var bus = context.getBean(PubSubService.class);
                  var messages = new ArrayList<String>();
                  bus.registerSubscriber("cacheinval", (topic, message) -> messages.add(message));
                  Cache cache = service.getCache("default-cache");
                  cache.put("key", "value");
                  assertThat(messages).containsExactly("local:default-cache/key");
                  service.getCache("local-cache").put("key", "local");
                  assertThat(messages).hasSize(1);
                  bus.publish("cacheinval", "other:default-cache/key");
                  assertThat(cache.get("key")).isNull();
                  cache.put("one", "one");
                  cache.put("two", "two");
                  bus.publish("cacheinval", "other:default-cache/__ALL__");
                  assertThat(cache.keySet()).isEmpty();
              });
    }

    @Test
    void startsAndStopsFactoryBackendsAndRemovesOwnedMetrics() {
        var backend = new AtomicReference<CountingCache>();
        var registry = new AtomicReference<MetricRegistry>();
        runner.withBean(CacheConfiguration.class, () -> new CacheConfiguration("owned", 20, Map.of(), true, descriptor -> {
            var cache = new CountingCache(descriptor);
            backend.set(cache);
            return cache;
        })).run(context -> {
            assertThat(context.getBean(CacheService.class)).isNotInstanceOf(AutoCloseable.class);
            registry.set(context.getBean(MetricRegistry.class));
            assertThat(backend.get().starts).isEqualTo(1);
            assertThat(registry.get().getMetrics()).isNotEmpty();
        });
        assertThat(backend.get().stops).isEqualTo(1);
        assertThat(registry.get().getMetrics()).isEmpty();
    }

    @Test
    void shutdownKeepsTheInvalidatorFailureAsCauseAndSuppressesCacheFailures() {
        var service = new CacheServiceImpl(List.of(), mock(ClusterService.class), mock(PubSubService.class),
                new MetricRegistry());
        var invalidator = mock(CachePubSubInvalidator.class);
        var cache = mock(CacheManagement.class);
        var failure = new IllegalStateException("invalidator close failed");
        var cacheFailure = new IllegalStateException("cache stop failed");
        service.invalidator = invalidator;
        service.caches.put("cache", cache);
        service.started = true;
        doThrow(failure).when(invalidator).close();
        doThrow(cacheFailure).when(cache).stop();

        assertThatThrownBy(service::stop).isInstanceOf(RepositoryException.class).hasMessage("Cache shutdown failed")
                .hasCause(failure).hasSuppressedException(cacheFailure);
        assertThat(failure.getSuppressed()).isEmpty();
        assertThat(service.invalidator).isNull();
        assertThat(service.caches).isEmpty();
        assertThat(service.programmaticCaches).isEmpty();
        assertThat(service.started).isFalse();
        service.stop();
        verify(invalidator).close();
        verify(cache).stop();
    }

    @Test
    void isolatesDataAndMetricsBetweenContextsWithTheSameCacheNames() {
        var firstRegistry = new AtomicReference<MetricRegistry>();
        runner.run(first -> {
            Cache cache = first.getBean(CacheService.class).getCache("default-cache");
            cache.put("key", "first");
            firstRegistry.set(first.getBean(MetricRegistry.class));
            runner.run(second -> {
                assertThat(second.getBean(CacheService.class).getCache("default-cache").get("key")).isNull();
                MetricRegistry registry = second.getBean(MetricRegistry.class);
                assertThat(registry).isNotSameAs(firstRegistry.get());
                assertThat(registry.getCounters().get(metric("write", "default-cache")).getCount()).isZero();
            });
            assertThat(firstRegistry.get().getCounters().get(metric("write", "default-cache")).getCount()).isEqualTo(1);
        });
        assertThat(firstRegistry.get().getMetrics()).isEmpty();
    }

    @Test
    void cleansFailedStartupWithoutRemovingApplicationOwnedMetrics() {
        var registry = new MetricRegistry();
        var counter = registry.counter(metric("read", "owned"));
        Gauge<Double> gauge = () -> 0.5;
        registry.register(metric("hit.ratio", "owned"), gauge);
        var backend = new AtomicReference<CountingCache>();
        runner.withBean(MetricRegistry.class, () -> registry)
              .withBean(CacheConfiguration.class, () -> new CacheConfiguration("owned", 20, Map.of(), true, descriptor -> {
                  var cache = new CountingCache(descriptor);
                  backend.set(cache);
                  return cache;
              })).run(context -> assertThat(context).hasFailed());
        assertThat(backend.get().starts).isEqualTo(1);
        assertThat(backend.get().stops).isEqualTo(1);
        assertThat(registry.getMetrics()).hasSize(2);
        assertThat(registry.getCounters().get(metric("read", "owned"))).isSameAs(counter);
        assertThat(registry.getGauges().get(metric("hit.ratio", "owned"))).isSameAs(gauge);
    }

    @Test
    void rejectsDuplicateCacheDefinitionsAndInvalidDefaults() {
        var definition = new CacheConfiguration("duplicate", 20, Map.of());
        runner.withBean("first", CacheConfiguration.class, () -> definition)
              .withBean("second", CacheConfiguration.class, () -> definition)
              .run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate cache: duplicate");
              });
        runner.withPropertyValues("nuxeo.cache.concurrencylevel=0").run(context -> assertThat(context).hasFailed());
    }

    @Test
    void letsFactoriesCaptureConstructorInjectedDependencies() {
        runner.withUserConfiguration(BackendConfiguration.class).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(Dependency.class).starts).isEqualTo(1);
        });
    }

    private static MetricName metric(String name, String cache) {
        return MetricName.build("nuxeo", "cache", name).tagged("cache", cache);
    }

    private static ApplicationContextRunner discoveredAutoConfigurations(String... included) {
        var exclusions = ImportCandidates.load(AutoConfiguration.class,
                Thread.currentThread().getContextClassLoader()).getCandidates().stream()
                .filter(candidate -> !List.of(included).contains(candidate)).collect(Collectors.joining(","));
        return new ApplicationContextRunner().withUserConfiguration(AutoConfigurationDiscovery.class)
                .withPropertyValues("spring.autoconfigure.exclude=" + exclusions);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigurationDiscovery {
    }

    private static class CountingCache extends InMemoryCacheImpl {

        int starts;

        int stops;

        CountingCache(CacheBackendConfiguration descriptor) {
            super(descriptor);
        }

        @Override
        public void start() {
            starts++;
        }

        @Override
        public void stop() {
            stops++;
        }
    }

    static class Dependency {
        int starts;
    }

    @Configuration(proxyBeanMethods = false)
    static class BackendConfiguration {

        @Bean
        Dependency dependency() {
            return new Dependency();
        }

        @Bean
        CacheConfiguration customCache(Dependency dependency) {
            return new CacheConfiguration("custom", 20, Map.of(), true, descriptor -> new InMemoryCacheImpl(descriptor) {
                @Override
                public void start() {
                    dependency.starts++;
                }
            });
        }
    }
}
