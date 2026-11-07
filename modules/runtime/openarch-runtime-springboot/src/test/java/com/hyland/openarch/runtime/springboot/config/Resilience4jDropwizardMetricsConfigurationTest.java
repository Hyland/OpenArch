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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;

class Resilience4jDropwizardMetricsConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Resilience4jDropwizardMetricsConfiguration.class)
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework",
                    "io.dropwizard.metrics5.SharedMetricRegistries"));

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void ownsIndependentRegistriesAndRetainsTheExistingBeanAlias(String mode) {
        var receiving = runner.withPropertyValues("openarch.runtime.mode=" + mode);
        receiving.run(first -> {
            assertThat(first).hasNotFailed().hasSingleBean(MetricRegistry.class);
            var metrics = first.getBean(MetricRegistry.class);
            assertThat(first.getBean("dropwizardMetricRegistry")).isSameAs(metrics);
            metrics.counter("application").inc();
            receiving.run(second -> {
                assertThat(second).hasNotFailed().hasSingleBean(MetricRegistry.class);
                var other = second.getBean(MetricRegistry.class);
                assertThat(other).isNotSameAs(metrics);
                assertThat(other.counter("application").getCount()).isZero();
            });
            assertThat(metrics.counter("application").getCount()).isEqualTo(1);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void suppliedRegistryKeepsApplicationMetricsWhenTheBinderCloses(String mode) {
        var metrics = new MetricRegistry();
        metrics.counter("application").inc();
        var retries = RetryRegistry.ofDefaults();
        var breakers = CircuitBreakerRegistry.ofDefaults();
        var limiters = TimeLimiterRegistry.ofDefaults();
        retries.retry("owned");
        breakers.circuitBreaker("owned");
        limiters.timeLimiter("owned");
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(MetricRegistry.class, () -> metrics)
                .withBean(RetryRegistry.class, () -> retries)
                .withBean(CircuitBreakerRegistry.class, () -> breakers)
                .withBean(TimeLimiterRegistry.class, () -> limiters).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(MetricRegistry.class);
                    assertThat(context.getBean(MetricRegistry.class)).isSameAs(metrics);
                    assertThat(metrics.getNames()).anySatisfy(name -> assertThat(name.getKey())
                            .isEqualTo(Resilience4jDropwizardMetricsBinder.RETRY_CALLS_METRIC));
                });
        assertThat(metrics.getNames()).containsOnly(MetricName.build("application"));
        retries.retry("after-close");
        breakers.circuitBreaker("after-close");
        limiters.timeLimiter("after-close");
        assertThat(metrics.getNames()).containsOnly(MetricName.build("application"));
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void closingAnOlderBinderPreservesTheNewOwnersGauges(String mode) {
        var metrics = new MetricRegistry();
        metrics.counter("application").inc();
        var retries = RetryRegistry.ofDefaults();
        retries.retry("owned");
        var name = MetricName.build(Resilience4jDropwizardMetricsBinder.RETRY_CALLS_METRIC)
                .tagged("name", "owned", "kind", "successful_without_retry");
        var receiving = runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(MetricRegistry.class, () -> metrics)
                .withBean(RetryRegistry.class, () -> retries);
        receiving.run(first -> receiving.run(second -> {
            var latest = metrics.getGauges().get(name);
            assertThat(latest).isNotNull();
            first.getSourceApplicationContext().close();
            assertThat(metrics.getGauges().get(name)).isSameAs(latest);
            retries.remove("owned");
            assertThat(metrics.getGauges()).doesNotContainKey(name);
            retries.retry("owned");
            assertThat(metrics.getGauges()).containsKey(name);
        }));
        assertThat(metrics.getNames()).containsOnly(MetricName.build("application"));
    }
}
