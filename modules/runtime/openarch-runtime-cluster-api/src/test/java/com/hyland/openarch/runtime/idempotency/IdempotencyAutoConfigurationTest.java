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
package com.hyland.openarch.runtime.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.runtime.idempotency.config.IdempotencyAutoConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class IdempotencyAutoConfigurationTest {

    private final ApplicationContextRunner runner = discoveryRunner();

    @Test
    void bootDiscoveryProvidesAHandlerThatReplaysResultsWithoutConsumerImports() {
        IdempotencyResultTypeRegistry.register("string", String.class);
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(IdempotencyHandler.class);
            var handler = context.getBean(IdempotencyHandler.class);
            var calls = new AtomicInteger();
            var first = handler.execute("request", "string", () -> "result-" + calls.incrementAndGet());
            var replay = handler.execute("request", "string", () -> "result-" + calls.incrementAndGet());
            assertThat(first.isFailure()).isFalse();
            assertThat(first.value()).isEqualTo("result-1");
            assertThat(first.replay()).isFalse();
            assertThat(replay.value()).isEqualTo(first.value());
            assertThat(replay.replay()).isTrue();
            assertThat(calls.get()).isEqualTo(1);
        });
    }

    @Test
    void theDefaultStoreIsAcquiredLazilyFromTheReceivingService() {
        var keys = mock(KeyValueService.class);
        when(keys.getKeyValueStore(IdempotencyHandler.DEFAULT_STORE_NAME)).thenReturn(mock(KeyValueStore.class));
        runner.withBean(KeyValueService.class, () -> keys).run(context -> {
            assertThat(context).hasNotFailed();
            verify(keys, never()).getKeyValueStore(IdempotencyHandler.DEFAULT_STORE_NAME);
            assertThat(context.getBean(IdempotencyHandler.class)).isInstanceOf(KeyValueStoreIdempotencyHandler.class);
            verify(keys).getKeyValueStore(IdempotencyHandler.DEFAULT_STORE_NAME);
        });
    }

    @Test
    void anApplicationHandlerOverridesTheDefaultWithoutAcquiringItsStore() {
        var keys = mock(KeyValueService.class);
        var handler = mock(IdempotencyHandler.class);
        runner.withBean(KeyValueService.class, () -> keys)
              .withBean(IdempotencyHandler.class, () -> handler)
              .run(context -> {
                  assertThat(context).hasNotFailed().hasSingleBean(IdempotencyHandler.class);
                  assertThat(context.getBean(IdempotencyHandler.class)).isSameAs(handler);
                  verify(keys, never()).getKeyValueStore(IdempotencyHandler.DEFAULT_STORE_NAME);
              });
    }

    private static ApplicationContextRunner discoveryRunner() {
        // Keep Boot discovery, but exclude unrelated repository auto-configurations on the test classpath.
        String exclusions = ImportCandidates.load(AutoConfiguration.class,
                IdempotencyAutoConfigurationTest.class.getClassLoader()).getCandidates().stream()
                .filter(name -> !name.equals(IdempotencyAutoConfiguration.class.getName())
                        && !name.equals(KeyValueAutoConfiguration.class.getName()))
                .collect(Collectors.joining(","));
        return new ApplicationContextRunner()
                .withUserConfiguration(Application.class)
                .withPropertyValues("spring.autoconfigure.exclude=" + exclusions);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Application {
    }
}
