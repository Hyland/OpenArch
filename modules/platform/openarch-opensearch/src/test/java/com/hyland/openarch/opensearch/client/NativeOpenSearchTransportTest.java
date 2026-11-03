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
package com.hyland.openarch.opensearch.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;
import com.hyland.openarch.common.resilience.Resilience4jRegistries;
import com.hyland.openarch.runtime.api.Framework;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.opensearch.client.opensearch._types.HealthStatus;

class NativeOpenSearchTransportTest {

    @Test
    void realHttpClientsRetainIndependentRetryCircuitSettingsAndSurviveOtherClientShutdown() throws Exception {
        var responses = new AtomicInteger(200);
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                String json = responses.get() == 200 ? "{\"status\":\"green\"}"
                        : "{\"error\":{\"type\":\"unavailable\",\"reason\":\"test unavailable\"},\"status\":503}";
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(responses.get(), bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var properties = new HashMap<>(Map.of("opensearch.addressList",
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "opensearch.restClient.retry.maxAttempts", "1",
                "opensearch.restClient.circuitBreaker.minimumNumberOfCalls", "1",
                "opensearch.restClient.circuitBreaker.slidingWindowSize", "2"));
        try (var legacy = mockStatic(Framework.class); var globals = mockStatic(Resilience4jRegistries.class);
                var first = new OpenSearchRestClientFactory(properties::get).create()) {
            properties.put("opensearch.restClient.retry.maxAttempts", "2");
            try (var second = new OpenSearchRestClientFactory(properties::get).create()) {
                var left = (OpenSearchRestClient) first;
                var right = (OpenSearchRestClient) second;
                assertThat(left.retry).isNotSameAs(right.retry);
                assertThat(left.retry.getRetryConfig().getMaxAttempts()).isEqualTo(1);
                assertThat(right.retry.getRetryConfig().getMaxAttempts()).isEqualTo(2);
                assertThat(left.circuitBreaker).isNotSameAs(right.circuitBreaker);
                assertThat(first.getHealthStatus(new String[0])).isEqualTo(HealthStatus.Green);
                responses.set(503);
                assertThatThrownBy(() -> first.getHealthStatus(new String[0])).isInstanceOf(RuntimeException.class);
                assertThat(left.circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
                assertThat(right.circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
                int previous = calls.get();
                assertThatThrownBy(() -> first.getHealthStatus(new String[0])).isInstanceOf(RuntimeException.class);
                assertThat(calls).hasValue(previous);
                responses.set(200);
                first.close();
                assertThat(second.getHealthStatus(new String[0])).isEqualTo(HealthStatus.Green);
                assertThat(right.circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
            }
            legacy.verifyNoInteractions();
            globals.verifyNoInteractions();
        } finally {
            server.stop(0);
        }
    }
}
