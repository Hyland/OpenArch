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
package com.hyland.openarch.rest.upload.test;

import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static com.hyland.openarch.rest.upload.UploadExternalUriClient.UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY;
import static com.hyland.openarch.rest.upload.UploadExternalUriClient.UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY;
import static com.hyland.openarch.rest.upload.UploadExternalUriClient.UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY;
import static com.hyland.openarch.rest.upload.config.UploadServiceConfiguration.UPLOAD_DNS_RESOLVER_BEAN;
import static com.hyland.openarch.rest.upload.test.UploadAPITest.EXTERNAL_URI;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;

import com.sun.net.httpserver.HttpServer;
import org.apache.http.HttpResponse;
import org.apache.http.HttpVersion;
import org.apache.http.client.HttpRequestRetryHandler;
import org.apache.http.client.ServiceUnavailableRetryStrategy;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.conn.DnsResolver;
import org.apache.http.entity.InputStreamEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.message.BasicHeader;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.message.BasicStatusLine;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.httpclient.RepositoryRetryHandler;
import jakarta.ws.rs.core.Response.Status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;
import com.hyland.openarch.rest.upload.UriWithHeaders;
import com.hyland.openarch.rest.upload.UploadDnsResolver;
import com.hyland.openarch.rest.upload.UploadExternalUriClient;
import com.hyland.openarch.rest.upload.UploadServiceImpl;
import com.hyland.openarch.rest.upload.config.UploadServiceConfiguration;
import com.hyland.openarch.rest.upload.malware.TestMalwareScanSettings;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;

@ExtendWith(MockitoExtension.class)
public class UploadExternalUriClientTest {

    private final MockEnvironment environment = new MockEnvironment();

    @Mock
    private HttpResponse headers;

    @Test
    void springConstructionUsesEnvironment() {
        HttpClientBuilder builder = Mockito.mock(HttpClientBuilder.class, Mockito.RETURNS_SELF);
        when(builder.build()).thenReturn(Mockito.mock(CloseableHttpClient.class));
        try (MockedStatic<HttpClients> clients = Mockito.mockStatic(HttpClients.class); AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            clients.when(HttpClients::custom).thenReturn(builder);
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("http", Map.of(
                    "hxpr.httpclient.retry.max-attempts", "5",
                    "hxpr.httpclient.retry.base-delay-ms", "250",
                    "hxpr.httpclient.retry.jitter-factor", "0.25",
                    "hxpr.httpclient.timeout.connect", "1000",
                    "hxpr.httpclient.timeout.connection-request", "2000",
                    "hxpr.httpclient.timeout.socket", "3000",
                    "hxpr.httpclient.pool.max-total", "80",
                    "hxpr.httpclient.pool.max-per-route", "40")));
            context.register(UploadServiceConfiguration.class);
            context.registerBean(UploadMalwareScanGate.class, UploadExternalUriClientTest::disabledGate);
            context.refresh();
            Mockito.verify(builder).setMaxConnTotal(80);
            Mockito.verify(builder).setMaxConnPerRoute(40);
            ArgumentCaptor<RequestConfig> config = ArgumentCaptor.forClass(RequestConfig.class);
            Mockito.verify(builder).setDefaultRequestConfig(config.capture());
            assertEquals(1000, config.getValue().getConnectTimeout());
            assertEquals(2000, config.getValue().getConnectionRequestTimeout());
            assertEquals(3000, config.getValue().getSocketTimeout());
            ArgumentCaptor<HttpRequestRetryHandler> retry = ArgumentCaptor.forClass(HttpRequestRetryHandler.class);
            Mockito.verify(builder).setRetryHandler(retry.capture());
            assertEquals(5, ReflectionTestUtils.getField(retry.getValue(), "maxTry"));
            assertEquals(250L, ReflectionTestUtils.getField(retry.getValue(), "baseDelayMs"));
            assertEquals(0.25, ReflectionTestUtils.getField(retry.getValue(), "jitterFactor"));
            Mockito.verify(builder).setDnsResolver(any(UploadDnsResolver.class));
        }
    }

    @Test
    void springConstructionUsesUploadDnsResolverBean() {
        HttpClientBuilder builder = Mockito.mock(HttpClientBuilder.class, Mockito.RETURNS_SELF);
        when(builder.build()).thenReturn(Mockito.mock(CloseableHttpClient.class));
        DnsResolver dnsResolver = Mockito.mock(DnsResolver.class);
        try (MockedStatic<HttpClients> clients = Mockito.mockStatic(HttpClients.class); AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            clients.when(HttpClients::custom).thenReturn(builder);
            context.registerBean("otherDnsResolver", DnsResolver.class, () -> Mockito.mock(DnsResolver.class));
            context.registerBean(UPLOAD_DNS_RESOLVER_BEAN, DnsResolver.class, () -> dnsResolver);
            context.register(UploadServiceConfiguration.class);
            context.registerBean(UploadMalwareScanGate.class, UploadExternalUriClientTest::disabledGate);
            context.refresh();
            Mockito.verify(builder).setDnsResolver(dnsResolver);
        }
    }

    @Test
    void shouldConfigurePoolTimeoutsAndRetryHandlerFromProperties() throws IOException {
        HttpClientBuilder builder = Mockito.mock(HttpClientBuilder.class, Mockito.RETURNS_SELF);
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        when(builder.build()).thenReturn(httpClient);
        try (MockedStatic<HttpClients> clients = Mockito.mockStatic(HttpClients.class)) {
            clients.when(HttpClients::custom).thenReturn(builder);
            UploadServiceImpl service = new UploadServiceImpl(new MockEnvironment()
                    .withProperty("hxpr.httpclient.retry.max-attempts", "5")
                    .withProperty("hxpr.httpclient.retry.base-delay-ms", "250")
                    .withProperty("hxpr.httpclient.retry.jitter-factor", "0.25")
                    .withProperty("hxpr.httpclient.timeout.connect", "1000")
                    .withProperty("hxpr.httpclient.timeout.connection-request", "2000")
                    .withProperty("hxpr.httpclient.timeout.socket", "3000")
                    .withProperty("hxpr.httpclient.pool.max-total", "80")
                    .withProperty("hxpr.httpclient.pool.max-per-route", "40"), disabledGate());
            service.start();

            Mockito.verify(builder).setMaxConnTotal(80);
            Mockito.verify(builder).setMaxConnPerRoute(40);

            ArgumentCaptor<RequestConfig> requestConfig = ArgumentCaptor.forClass(RequestConfig.class);
            Mockito.verify(builder).setDefaultRequestConfig(requestConfig.capture());
            assertEquals(1000, requestConfig.getValue().getConnectTimeout());
            assertEquals(2000, requestConfig.getValue().getConnectionRequestTimeout());
            assertEquals(3000, requestConfig.getValue().getSocketTimeout());

            ArgumentCaptor<HttpRequestRetryHandler> retryHandler = ArgumentCaptor.forClass(HttpRequestRetryHandler.class);
            Mockito.verify(builder).setRetryHandler(retryHandler.capture());
            assertInstanceOf(RepositoryRetryHandler.class, retryHandler.getValue());
            assertEquals(5, ReflectionTestUtils.getField(retryHandler.getValue(), "maxTry"));
            assertEquals(250L, ReflectionTestUtils.getField(retryHandler.getValue(), "baseDelayMs"));
            assertEquals(0.25, ReflectionTestUtils.getField(retryHandler.getValue(), "jitterFactor"));
            Mockito.verify(builder).setServiceUnavailableRetryStrategy(any(ServiceUnavailableRetryStrategy.class));
            service.stop();
        }
    }

    @Test
    void shouldConfigureTimeoutsAndRetryHandlerAndCloseHttpClient() throws IOException {
        HttpClientBuilder builder = Mockito.mock(HttpClientBuilder.class, Mockito.RETURNS_SELF);
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        when(builder.build()).thenReturn(httpClient);
        try (MockedStatic<HttpClients> clients = Mockito.mockStatic(HttpClients.class)) {
            clients.when(HttpClients::custom).thenReturn(builder);
            UploadServiceImpl service = new UploadServiceImpl(new MockEnvironment(), disabledGate());
            service.start();

            Mockito.verify(builder).setMaxConnTotal(50);
            Mockito.verify(builder).setMaxConnPerRoute(50);

            ArgumentCaptor<RequestConfig> requestConfig = ArgumentCaptor.forClass(RequestConfig.class);
            Mockito.verify(builder).setDefaultRequestConfig(requestConfig.capture());
            assertEquals(5000, requestConfig.getValue().getConnectTimeout());
            assertEquals(5000, requestConfig.getValue().getConnectionRequestTimeout());
            assertEquals(5000, requestConfig.getValue().getSocketTimeout());

            ArgumentCaptor<HttpRequestRetryHandler> retryHandler = ArgumentCaptor.forClass(HttpRequestRetryHandler.class);
            Mockito.verify(builder).setRetryHandler(retryHandler.capture());
            assertInstanceOf(RepositoryRetryHandler.class, retryHandler.getValue());
            Mockito.verify(builder).setServiceUnavailableRetryStrategy(any(ServiceUnavailableRetryStrategy.class));
            Mockito.verify(builder).disableCookieManagement();
            Mockito.verify(builder).disableRedirectHandling();
            Mockito.verify(builder).setDnsResolver(any(UploadDnsResolver.class));

            service.stop();
            service.stop();
            Mockito.verify(httpClient).close();
        }
    }

    @Test
    void shouldRejectNonPositivePoolLimits() {
        var service = new UploadServiceImpl(new MockEnvironment().withProperty("hxpr.httpclient.pool.max-total", "0"),
                disabledGate());
        assertThrows(IllegalArgumentException.class, service::start);
    }

    @Test
    public void testUriIsReturnedAsExpected() throws IOException, URISyntaxException {
        String body = "https://www.example.com/images/earth/earth-night.jpeg";
        URI returnedUri = getUriWithHeaders(getInputStream(body)).uri();
        assertEquals(body, returnedUri.toString());
    }

    @Test
    public void testOneCommentedLineIsAddedAsHeaders() throws IOException, URISyntaxException {
        String body =
                     """
                     # Authorization: Bearer 0b79bab50daca910b000d4f1a2b675d604257e42
                     https://www.example.com/images/earth/earth-night.jpeg
                     """;
        UriWithHeaders uriWithHeaders = getUriWithHeaders(getInputStream(body));
        assertEquals("Bearer 0b79bab50daca910b000d4f1a2b675d604257e42", uriWithHeaders.headers().get("Authorization"));
        assertEquals("https://www.example.com/images/earth/earth-night.jpeg", uriWithHeaders.uri().toString());
    }

    @Test
    public void testUriIsMalformed() {
        String body = "https:// malformed uri /images/earth/earth-night.jpeg";
        InputStream inputStream = getInputStream(body);
        assertThrows(URISyntaxException.class, () -> getUriWithHeaders(inputStream));
    }

    @Test
    public void testMoreThanOneUriShouldThrowException() {
        String body =
                """
                # Authorization: Bearer 0b79bab50daca910b000d4f1a2b675d604257e42
                # Cookie: cookie1
                https://www.example.com/images/earth/earth-night.jpeg
                https://github.githubassets.com/assets/apple-touch-icon-144x144-b882e354c005.png
                """;
        InputStream inputStream = getInputStream(body);
        assertThrows(URISyntaxException.class, () -> getUriWithHeaders(inputStream));
    }

    @Test
    void shouldThrowExceptionWhenNoContentTypeHeader() {
        HttpResponse httpHeaders = new BasicHttpResponse(HttpVersion.HTTP_1_1, 200, "OK");
        UploadExternalUriClient client = getUploadExternalUriManager();
        var e = assertThrows(RepositoryException.class, () ->  client.getMimeTypeAndEncoding(httpHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), e.getStatusCode());
    }

    @Test
    public void testNoUriShouldThrowException() {
        String body =
                """
                # Authorization: Bearer 0b79bab50daca910b000d4f1a2b675d604257e42
                # Cookie: cookie1
                """;
        InputStream inputStream = getInputStream(body);
        assertThrows(URISyntaxException.class, () -> getUriWithHeaders(inputStream));
    }

    @Test
    public void testDownloadFromExternalUri() throws IOException, URISyntaxException {
        try (CloseableHttpClient httpClient = HttpClients.createDefault()) {
            UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);
            try (CloseableHttpResponse response = client.downloadResourceFromURI(UriWithHeaders.of(getInputStream(EXTERNAL_URI)))) {
                assertEquals(Status.OK.getStatusCode(), response.getStatusLine().getStatusCode());
                assertNotNull(response.getEntity().getContent());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 300, 301, 302, 303, 307, 308 })
    public void testRedirectPrevention(int redirectCode) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "/target");
            exchange.sendResponseHeaders(redirectCode, -1);
            exchange.close();
        });
        server.createContext("/target", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();

        environment.withProperty(UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY, "true");
        UploadServiceImpl service = new UploadServiceImpl(environment, disabledGate());
        try {
            // UploadDnsResolver rejects loopback (covered by UploadDnsResolverTest); skip it so the production
            // client configuration can reach the local server and its redirect handling can be verified
            HttpClientBuilder builder = Mockito.spy(HttpClientBuilder.create());
            Mockito.doReturn(builder).when(builder).setDnsResolver(any());
            try (MockedStatic<HttpClients> clients = Mockito.mockStatic(HttpClients.class)) {
                clients.when(HttpClients::custom).thenReturn(builder);
                service.start();
            }
            CloseableHttpClient httpClient = (CloseableHttpClient) ReflectionTestUtils.getField(service, "httpClient");
            UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);
            URI redirectUri = URI.create("http://127.0.0.1:%d/redirect".formatted(server.getAddress().getPort()));
            RepositoryException exception = assertThrows(RepositoryException.class,
                    () -> client.downloadResourceFromURI(new UriWithHeaders(redirectUri, Map.of())));
            assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
            assertEquals("Stream download response code is: %d".formatted(redirectCode),  exception.getMessage());
        } finally {
            try {
                service.stop();
            } finally {
                server.stop(0);
            }
        }
    }

    @Test
    public void testInvalidUriSchemeHTTP() throws IOException, URISyntaxException {
        String body = "http://www.example.com/images/earth/earth-night.jpeg";
        assertFalse(isValidUri(getInputStream(body)));
    }

    @Test
    public void testInvalidUriSchemeHTTPWithAllowInsecureProperty() throws IOException, URISyntaxException {
        environment.withProperty(UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY, "true");
        String body = "http://www.example.com/images/earth/earth-night.jpeg";
        assertTrue(isValidUri(getInputStream(body)));
    }

    @Test
    public void testUriHostNotInAllowedHostListProperty() throws IOException, URISyntaxException {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "hello.com");
        String body = "https://www.example.com/images/earth/earth-night.jpeg";
        assertFalse(isValidUri(getInputStream(body)));
    }

    @Test
    public void testUriHostInAllowedHostListProperty() throws IOException, URISyntaxException {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com");
        String body = "https://www.example.com/images/earth/earth-night.jpeg";
        assertTrue(isValidUri(getInputStream(body)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://www.example.com/earth.jpeg",
            "https://WWW.EXAMPLE.COM/earth.jpeg",
            "https://WWW.HYLAND.COM/earth.jpeg"
    })
    void testUriHostInAllowedHostListPropertyIgnoresCase(String body) throws IOException, URISyntaxException {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.hyland.com,WWW.Example.com");
        assertTrue(isValidUri(getInputStream(body)));
    }

    @Test
    public void testGetMimeTypeFromResponseHeader() {
        when(headers.getFirstHeader("Content-Type")).thenReturn(new BasicHeader("Content-Type", "text/plain"));
        assertEquals("text/plain", getMimeTypeAndEncoding(headers).mimeType());
    }

    @Test
    public void testGetEncodingFromResponseHeader() {
        when(headers.getFirstHeader("Content-Type")).thenReturn(new BasicHeader("Content-Type", "text/plain; charset=iso-8859-1"));
        assertEquals("ISO-8859-1", getMimeTypeAndEncoding(headers).encoding());
    }

    @Test
    void shouldThrowExceptionWhenNoAllowedHostList() throws IOException, URISyntaxException {
        environment.withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);
        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(getInputStream(body));

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(uriWithHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
    }

    @Test
    void shouldThrowExceptionWhenEmptyAllowedHostList() throws IOException, URISyntaxException {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);
        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(getInputStream(body));

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(uriWithHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
    }

    @Test
    void shouldThrowExceptionWhenNullResponse() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        when(httpClient.execute(any(HttpGet.class))).thenReturn(null);

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(getInputStream(body));

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(uriWithHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
    }

    @Test
    void shouldThrowRepositoryExceptionWhenExecuteThrowsInterruptedIOException() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        InterruptedIOException cause = new InterruptedIOException("Read timed out");
        when(httpClient.execute(any(HttpGet.class))).thenThrow(cause);

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(getInputStream(body));

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(uriWithHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
        assertSame(cause, exception.getCause());
        assertEquals("IOException occurred during stream download of URI: %s.  Read timed out".formatted(uriWithHeaders.uri()),
                exception.getMessage());
    }

    @Test
    void shouldThrowRepositoryExceptionWhenSendThrowsIOException() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        IOException cause = new IOException("Connection reset");
        when(httpClient.execute(any(HttpGet.class))).thenThrow(cause);

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(getInputStream(body));

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(uriWithHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
        assertSame(cause, exception.getCause());
        assertEquals("IOException occurred during stream download of URI: %s.  Connection reset".formatted(uriWithHeaders.uri()),
                exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenNullResponseBody() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        CloseableHttpResponse response = Mockito.mock(CloseableHttpResponse.class);

        when(httpClient.execute(any(HttpGet.class))).thenReturn(response);
        when(response.getEntity()).thenReturn(null);

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(getInputStream(body));

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(uriWithHeaders));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
        Mockito.verify(response).close();
    }

    @Test
    void shouldCloseResponseWhenStatusIsNotOK() throws Exception {
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        CloseableHttpResponse response = Mockito.mock(CloseableHttpResponse.class);
        when(httpClient.execute(any(HttpGet.class))).thenReturn(response);
        when(response.getEntity()).thenReturn(new InputStreamEntity(getInputStream("not found")));
        when(response.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 404, "Not Found"));
        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> client.downloadResourceFromURI(new UriWithHeaders(URI.create(EXTERNAL_URI), Map.of())));
        assertEquals(BAD_REQUEST.getStatusCode(), exception.getStatusCode());
        assertEquals("Stream download response code is: 404", exception.getMessage());
        Mockito.verify(response).close();
    }

    @Test
    void shouldThrow400WhenForbiddenHeaderPassed() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com,www.hyland.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            # Cookie: secret
            # other comment

            https://www.example.com/images/earth/earth-night.jpeg
            """;

        var e = assertThrows(RepositoryException.class, () -> client.downloadResourceFromURI(UriWithHeaders.of(getInputStream(body))));
        assertEquals(BAD_REQUEST.getStatusCode(), e.getStatusCode());
        Mockito.verifyNoInteractions(httpClient);
    }

    @Test
    void shouldThrow400WhenNoHeadersAllowedButPassed() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        var e = assertThrows(RepositoryException.class, () -> client.downloadResourceFromURI(UriWithHeaders.of(getInputStream(body))));
        assertEquals(400, e.getStatusCode());
        Mockito.verifyNoInteractions(httpClient);
    }

    @Test
    void shouldParseDefaultHeaderSuccessfully() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        CloseableHttpResponse response = Mockito.mock(CloseableHttpResponse.class);

        when(httpClient.execute(any(HttpGet.class))).thenReturn(response);
        when(response.getEntity()).thenReturn(new InputStreamEntity(getInputStream("ok")));
        when(response.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            https://www.example.com/images/earth/earth-night.jpeg
            """;
        client.downloadResourceFromURI(UriWithHeaders.of(getInputStream(body)));
        ArgumentCaptor<HttpGet> requestCaptor = ArgumentCaptor.forClass(HttpGet.class);
        Mockito.verify(httpClient).execute(requestCaptor.capture());
        HttpGet capturedRequest = requestCaptor.getValue();
        assertEquals("GET", capturedRequest.getMethod());
        assertEquals("https://www.example.com/images/earth/earth-night.jpeg", capturedRequest.getURI().toString());
        assertEquals(1, capturedRequest.getAllHeaders().length);
        assertEquals("Bearer token", capturedRequest.getFirstHeader("Authorization").getValue());
    }

    @Test
    void shouldPassMoreThanOneHeaderIfAllowedAndIgnoreBlankLinesAndComments() throws Exception {
        environment.withProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "www.example.com")
                .withProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY, "Authorization,Cookie,Header");
        CloseableHttpClient httpClient = Mockito.mock(CloseableHttpClient.class);
        CloseableHttpResponse response = Mockito.mock(CloseableHttpResponse.class);

        when(httpClient.execute(any(HttpGet.class))).thenReturn(response);
        when(response.getEntity()).thenReturn(new InputStreamEntity(getInputStream("ok")));
        when(response.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));

        UploadExternalUriClient client = new UploadExternalUriClient(httpClient, environment::getProperty);

        String body = """
            # Authorization: Bearer token
            # Cookie: cookie

            #Header: header
            # comment line should be ignored

            https://www.example.com/images/earth/earth-night.jpeg
            """;
        client.downloadResourceFromURI(UriWithHeaders.of(getInputStream(body)));
        ArgumentCaptor<HttpGet> requestCaptor = ArgumentCaptor.forClass(HttpGet.class);
        Mockito.verify(httpClient).execute(requestCaptor.capture());
        HttpGet capturedRequest = requestCaptor.getValue();
        assertEquals(3, capturedRequest.getAllHeaders().length);
        assertEquals("cookie", capturedRequest.getFirstHeader("Cookie").getValue());
        assertEquals("header", capturedRequest.getFirstHeader("Header").getValue());
        assertEquals("Bearer token", capturedRequest.getFirstHeader("Authorization").getValue());
        assertNull(capturedRequest.getFirstHeader("comment"));
    }

    private UploadExternalUriClient getUploadExternalUriManager() {
        return new UploadExternalUriClient(Mockito.mock(CloseableHttpClient.class), environment::getProperty);
    }

    private boolean isValidUri(InputStream inputStream) throws IOException, URISyntaxException {
        UploadExternalUriClient uriManager = getUploadExternalUriManager();
        UriWithHeaders uriWithHeaders = UriWithHeaders.of(inputStream);
        return uriManager.isValidURI(uriWithHeaders.uri());
    }

    private UriWithHeaders getUriWithHeaders(InputStream inputStream) throws IOException, URISyntaxException {
        return UriWithHeaders.of(inputStream);
    }

    private UploadExternalUriClient.MimeTypeAndEncoding getMimeTypeAndEncoding(HttpResponse headers) {
        return getUploadExternalUriManager().getMimeTypeAndEncoding(headers);
    }

    private InputStream getInputStream(String body) {
        return new ByteArrayInputStream(body.getBytes(UTF_8));
    }
    /** These tests don't store uploads: the malware scan gate is never asked. */
    private static UploadMalwareScanGate disabledGate() {
        return new UploadMalwareScanGate(TestMalwareScanSettings.defaults(), null);
    }
}
