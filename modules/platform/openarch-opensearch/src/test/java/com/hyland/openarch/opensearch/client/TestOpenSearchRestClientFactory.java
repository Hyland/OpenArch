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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.ADDRESS_LIST_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.CIRCUIT_BREAKER_FAILURE_RATE_THRESHOLD_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.CIRCUIT_BREAKER_MINIMUM_NUMBER_OF_CALLS_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.CIRCUIT_BREAKER_SLIDING_WINDOW_SIZE_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.CIRCUIT_BREAKER_WAIT_DURATION_IN_OPEN_STATE_MS_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.PASSWORD_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.RETRY_MAX_ATTEMPTS_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.RETRY_WAIT_DURATION_MS_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.TRUST_STORE_PASSWORD_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.TRUST_STORE_PATH_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.TRUST_STORE_TYPE_PROP;
import static com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory.USERNAME_PROP;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.util.Map;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link OpenSearchRestClientFactory#create()} using explicit property sources.
 */
public class TestOpenSearchRestClientFactory {

    private static final String TRUSTSTORE_PASSWORD = "changeit";

    @TempDir
    static Path tempDir;

    private static Path emptyTruststorePath;

    @BeforeAll
    static void createEmptyTruststore() throws KeyStoreException, IOException, NoSuchAlgorithmException,
            CertificateException {
        // A valid but empty PKCS12 keystore is enough to exercise the SSL branch of addClientCallback:
        // the factory only needs to produce a non-null SSLContext from it.
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(null, TRUSTSTORE_PASSWORD.toCharArray());
        emptyTruststorePath = tempDir.resolve("truststore.p12");
        try (var out = Files.newOutputStream(emptyTruststorePath)) {
            keyStore.store(out, TRUSTSTORE_PASSWORD.toCharArray());
        }
    }

    @Test
    public void testCreateWithDefaults() {
        // No properties set: all defaults apply. localhost:9200 does not need to be reachable,
        // the transport is created lazily on first request.
        try (OpenSearchRestClient restClient = createClient(Map.of())) {
            assertNotNull(restClient.retry);
            assertEquals(OpenSearchRetryFactory.DEFAULT_MAX_ATTEMPTS,
                    restClient.retry.getRetryConfig().getMaxAttempts());
            assertNotNull(restClient.circuitBreaker);
            assertEquals(OpenSearchCircuitBreakerFactory.DEFAULT_SLIDING_WINDOW_SIZE,
                    restClient.circuitBreaker.getCircuitBreakerConfig().getSlidingWindowSize());
        }
    }

    @Test
    public void testCreateWiresConfiguredRetry() {
        try (OpenSearchRestClient restClient = createClient(Map.of(RETRY_MAX_ATTEMPTS_PROP, "5",
                RETRY_WAIT_DURATION_MS_PROP, "10"))) {
            assertNotNull(restClient.retry);
            assertEquals(5, restClient.retry.getRetryConfig().getMaxAttempts());
        }
    }

    @Test
    public void testCreateWiresConfiguredCircuitBreaker() {
        try (OpenSearchRestClient restClient = createClient(Map.of(
                CIRCUIT_BREAKER_FAILURE_RATE_THRESHOLD_PROP, "75",
                CIRCUIT_BREAKER_SLIDING_WINDOW_SIZE_PROP, "20",
                CIRCUIT_BREAKER_MINIMUM_NUMBER_OF_CALLS_PROP, "8",
                CIRCUIT_BREAKER_WAIT_DURATION_IN_OPEN_STATE_MS_PROP, "5000"))) {
            assertNotNull(restClient.circuitBreaker);
            assertEquals(75.0f, restClient.circuitBreaker.getCircuitBreakerConfig().getFailureRateThreshold());
            assertEquals(20, restClient.circuitBreaker.getCircuitBreakerConfig().getSlidingWindowSize());
            assertEquals(8, restClient.circuitBreaker.getCircuitBreakerConfig().getMinimumNumberOfCalls());
            assertEquals(5000L,
                    restClient.circuitBreaker.getCircuitBreakerConfig().getWaitIntervalFunctionInOpenState().apply(1));
        }
    }

    @Test
    public void testCreateWrapsInvalidHostUri() {
        // A hostname containing a space cannot be parsed by HttpHost.create and must be wrapped
        // in a RepositoryException.
        RepositoryException e = assertThrows(RepositoryException.class,
                () -> createClient(Map.of(ADDRESS_LIST_PROP, "http://bad host:9200")));
        assertInstanceOf(URISyntaxException.class, e.getCause());
    }

    @Test
    public void testCreateWithCredentials() {
        try (OpenSearchRestClient client = createClient(Map.of(USERNAME_PROP, "admin", PASSWORD_PROP, "secret"))) {
            assertNotNull(client);
        }
    }

    @Test
    public void testCreateWithTruststore() {
        // Covers the SSL branch of addClientCallback (sslContext != null).
        try (OpenSearchRestClient client = createClient(Map.of(
                TRUST_STORE_PATH_PROP, emptyTruststorePath.toString(),
                TRUST_STORE_PASSWORD_PROP, TRUSTSTORE_PASSWORD,
                TRUST_STORE_TYPE_PROP, "PKCS12"))) {
            assertNotNull(client);
        }
    }

    @Test
    public void testCreateFailsOnMissingTruststore() {
        RepositoryException e = assertThrows(RepositoryException.class,
                () -> createClient(Map.of(TRUST_STORE_PATH_PROP, "/does/not/exist.jks")));
        assertNotNull(e.getCause());
    }

    private OpenSearchRestClient createClient(Map<String, String> properties) {
        return assertInstanceOf(OpenSearchRestClient.class,
                new OpenSearchRestClientFactory(properties::get).create());
    }
}
