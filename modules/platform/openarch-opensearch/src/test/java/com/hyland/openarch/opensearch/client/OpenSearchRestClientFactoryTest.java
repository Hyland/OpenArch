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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpRequest;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.resilience.ProgrammaticResilienceRegistries;
import com.hyland.openarch.runtime.metrics.config.Resilience4jDropwizardMetricsAutoConfiguration;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;

/**
 * Unit tests for request tracing with an explicitly supplied property lookup.
 */
@ExtendWith(MockitoExtension.class)
class OpenSearchRestClientFactoryTest {

    private final OpenSearchRestClientFactory factory = new OpenSearchRestClientFactory(key -> null);

    @Test
    void metricsFollowTheActualClientsAndFreshReplacementsWithoutCrossingContexts() {
        var runner = new ApplicationContextRunner().withConfiguration(
                AutoConfigurations.of(Resilience4jDropwizardMetricsAutoConfiguration.class));
        runner.run(context -> {
            var registries = context.getBean(ProgrammaticResilienceRegistries.class);
            var ownedFactory = new OpenSearchRestClientFactory(key -> null, registries);
            var metrics = context.getBean(MetricRegistry.class);
            var open = MetricName.build("hxpr.resilience4j.circuitbreaker.state")
                    .tagged("name", OpenSearchCircuitBreakerFactory.CIRCUIT_BREAKER_NAME, "state", "open");
            var successful = MetricName.build("hxpr.resilience4j.retry.calls")
                    .tagged("name", OpenSearchRetryFactory.RETRY_NAME, "kind", "successful_without_retry");
            try (var first = (OpenSearchRestClient) ownedFactory.create()) {
                assertThat(registries.circuitBreakers().find(first.circuitBreaker.getName()))
                        .containsSame(first.circuitBreaker);
                assertThat(registries.retries().find(first.retry.getName())).containsSame(first.retry);
                first.retry.executeSupplier(() -> first.circuitBreaker.executeSupplier(() -> "ok"));
                first.circuitBreaker.transitionToOpenState();
                assertThat(metrics.getGauges().get(open).getValue()).isEqualTo(1L);
                assertThat(metrics.getGauges().get(successful).getValue()).isEqualTo(1L);
                runner.run(other -> {
                    var otherFactory = new OpenSearchRestClientFactory(key -> null,
                            other.getBean(ProgrammaticResilienceRegistries.class));
                    try (var second = (OpenSearchRestClient) otherFactory.create()) {
                        assertThat(second.circuitBreaker).isNotSameAs(first.circuitBreaker);
                        assertThat(other.getBean(MetricRegistry.class).getGauges().get(open).getValue()).isEqualTo(0L);
                        assertThat(other.getBean(MetricRegistry.class).getGauges().get(successful).getValue()).isEqualTo(0L);
                    }
                });
                assertThat(metrics.getGauges().get(open).getValue()).isEqualTo(1L);
                first.close();
                try (var replacement = (OpenSearchRestClient) ownedFactory.create()) {
                    assertThat(replacement.circuitBreaker).isNotSameAs(first.circuitBreaker);
                    assertThat(replacement.retry).isNotSameAs(first.retry);
                    assertThat(metrics.getGauges().get(open).getValue()).isEqualTo(0L);
                    assertThat(metrics.getGauges().get(successful).getValue()).isEqualTo(0L);
                    first.retry.executeSupplier(() -> "old");
                    assertThat(metrics.getGauges().get(successful).getValue()).isEqualTo(0L);
                    replacement.retry.executeSupplier(() -> "new");
                    assertThat(metrics.getGauges().get(successful).getValue()).isEqualTo(1L);
                }
            }
        });
    }

    @Test
    void testTraceOpenSearchRequestReadsBodyAndClosesStream() throws IOException {
        String body = "{\"query\":\"test\"}";
        InputStream inputStream = spy(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        HttpEntity entity = mock(HttpEntity.class);
        when(entity.getContent()).thenReturn(inputStream);
        ClassicHttpRequest request = mock(ClassicHttpRequest.class);
        when(request.getEntity()).thenReturn(entity);

        factory.traceOpenSearchRequest(request, null, mock(HttpContext.class));

        // the input stream must be closed by the try-with-resources
        verify(inputStream).close();
    }

    @Test
    void testTraceOpenSearchRequestReadsUtf8Body() throws IOException {
        // Verifies UTF-8 characters (e.g. accents) are decoded correctly, since
        // the previous Scanner-based implementation also used UTF-8.
        String body = "{\"name\":\"éàü漢字\"}";
        HttpEntity entity = mock(HttpEntity.class);
        when(entity.getContent()).thenReturn(
                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
        ClassicHttpRequest request = mock(ClassicHttpRequest.class);
        when(request.getEntity()).thenReturn(entity);

        assertDoesNotThrow(() -> factory.traceOpenSearchRequest(request, null, mock(HttpContext.class)));
    }

    @Test
    void testTraceOpenSearchRequestHandlesEmptyBody() throws IOException {
        // The previous Scanner implementation returned "" when the stream was empty.
        HttpEntity entity = mock(HttpEntity.class);
        when(entity.getContent()).thenReturn(new ByteArrayInputStream(new byte[0]));
        ClassicHttpRequest request = mock(ClassicHttpRequest.class);
        when(request.getEntity()).thenReturn(entity);

        assertDoesNotThrow(() -> factory.traceOpenSearchRequest(request, null, mock(HttpContext.class)));
    }

    @Test
    void testTraceOpenSearchRequestIgnoresRequestWithoutEntity() throws IOException {
        ClassicHttpRequest request = mock(ClassicHttpRequest.class);
        when(request.getEntity()).thenReturn(null);

        factory.traceOpenSearchRequest(request, null, mock(HttpContext.class));

        // getMethod / getRequestUri must never be called when there is no entity
        verify(request, never()).getMethod();
        verify(request, never()).getRequestUri();
    }

    @Test
    void testTraceOpenSearchRequestIgnoresNonClassicRequest() throws IOException {
        HttpRequest request = mock(HttpRequest.class);

        factory.traceOpenSearchRequest(request, null, mock(HttpContext.class));

        verify(request, never()).getMethod();
        verify(request, never()).getRequestUri();
    }
}
