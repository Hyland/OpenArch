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
package com.hyland.openarch.rest.upload;

import static jakarta.ws.rs.core.HttpHeaders.CONTENT_TYPE;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.Map;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import jakarta.ws.rs.core.Response;

import org.apache.http.Header;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.entity.ContentType;
import org.apache.http.impl.client.CloseableHttpClient;
import com.hyland.openarch.rest.LegacyRestDocumentRuntimeServices;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bean allowing the download of object from an external uri.
 */
public class UploadExternalUriClient {

    private static final Logger log = LoggerFactory.getLogger(UploadExternalUriClient.class);

    public static final String UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY = "hxp.rest.upload.uri.scheme.allowInsecure";

    public static final String UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY = "hxp.rest.upload.uri.allowedHostList";

    public static final String UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY = "hxp.rest.upload.uri.allowedHeadersList";

    private static final String DEFAULT_ALLOWED_HEADERS = "Authorization";

    private static final String SCHEME_HTTPS = "https";

    private final CloseableHttpClient httpClient;

    private final Function<String, String> properties;

    public UploadExternalUriClient(CloseableHttpClient httpClient) {
        this.httpClient = httpClient;
        properties = null;
    }

    public UploadExternalUriClient(CloseableHttpClient httpClient, Function<String, String> properties) {
        this.httpClient = httpClient;
        this.properties = Objects.requireNonNull(properties);
    }

    /**
     * Downloads a resource. The caller must close the returned response after consuming its entity.
     *
     * @throws RepositoryException with status 400 if the URI is invalid or the download fails
     */
    public CloseableHttpResponse downloadResourceFromURI(UriWithHeaders uriWithHeaders) {
        URI uri = uriWithHeaders.uri();
        if (!isValidURI(uri)) {
            throw new RepositoryException("Invalid URI %s".formatted(uri), BAD_REQUEST.getStatusCode());
        }
        var headers = uriWithHeaders.headers();
        validateHeaders(headers);
        try {
            HttpGet request = new HttpGet(uri);
            headers.forEach(request::setHeader);
            log.info("Downloading resource from {}", uri.getHost());
            CloseableHttpResponse response = httpClient.execute(request);
            if (response == null) {
                throw new RepositoryException("Error during stream downloading of URI: %s".formatted(uri), BAD_REQUEST.getStatusCode());
            }
            if (response.getEntity() == null || response.getStatusLine().getStatusCode() != Response.Status.OK.getStatusCode()) {
                try (response) {
                    if (response.getEntity() == null) {
                        throw new RepositoryException("Error during stream downloading of URI: %s".formatted(uri), BAD_REQUEST.getStatusCode());
                    }
                    throw new RepositoryException("Stream download response code is: %s".formatted(response.getStatusLine().getStatusCode()), BAD_REQUEST.getStatusCode());
                }
            }
            return response;
        } catch (IOException e) {
            throw new RepositoryException("IOException occurred during stream download of URI: %s.  %s".formatted(uri, e.getMessage()),
                    e, BAD_REQUEST.getStatusCode());
        }
    }

    public boolean isValidURI(URI uri) {
        boolean isUriSchemeInsecureAllowed = properties == null
                ? LegacyRestDocumentRuntimeServices.isBooleanPropertyTrue(UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY)
                : Boolean.parseBoolean(properties.apply(UPLOAD_URI_SCHEME_ALLOW_INSECURE_PROPERTY));
        String hosts = properties == null
                ? LegacyRestDocumentRuntimeServices.getProperty(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY, "*")
                : Objects.requireNonNullElse(properties.apply(UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY), "*");
        List<String> uriAllowedHostList = Arrays.asList(hosts.split(","));
        return (isUriInAllowedHostList(uriAllowedHostList, uri)
                && (uri.getScheme().equalsIgnoreCase(SCHEME_HTTPS) || isUriSchemeInsecureAllowed));
    }

    private void validateHeaders(Map<String, String> inputHeaders) {
        List<String> headersAllowedList = getAllowedHeaders();
        for (String headerName : inputHeaders.keySet()) {
            if (!headersAllowedList.contains(headerName)) {
                throw new RepositoryException("Request payload contains forbidden header: %s".formatted(headerName), BAD_REQUEST.getStatusCode());
            }
        }
    }

    public MimeTypeAndEncoding getMimeTypeAndEncoding(HttpResponse response) {
        ContentType contentType = getContentType(response);
        String mimeType = contentType.getMimeType();
        Charset charset = contentType.getCharset();
        String encoding = charset == null ? null : charset.name();
        return new MimeTypeAndEncoding(mimeType, encoding);
    }

    private boolean isUriInAllowedHostList(List<String> uriAllowedHostList, URI uri) {
        // check if property uriAllowedHostList is empty
        if (uriAllowedHostList.size() == 1 && "".equals(uriAllowedHostList.get(0))) {
            log.error("Property {} is not set", UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY);
            return false;
        }
        return uriAllowedHostList.stream().anyMatch(hostname -> hostname.equals("*") || hostname.equals(uri.getHost()));
    }

    private ContentType getContentType(HttpResponse response) {
        Header headerContentType = response.getFirstHeader(CONTENT_TYPE);
        if (headerContentType == null) {
            throw new RepositoryException("Content-Type not found in response headers of stream download URI", BAD_REQUEST.getStatusCode());
        }
        return ContentType.parse(headerContentType.getValue());
    }

    private List<String> getAllowedHeaders() {
        if (properties == null && !LegacyRestDocumentRuntimeServices.isInitialized()) {
            return List.of();
        }
        String headers = properties == null
                ? LegacyRestDocumentRuntimeServices.getProperty(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY,
                        DEFAULT_ALLOWED_HEADERS)
                : Objects.requireNonNullElse(properties.apply(UPLOAD_URI_ALLOWED_HEADER_LIST_PROPERTY),
                        DEFAULT_ALLOWED_HEADERS);
        return Arrays.stream(headers.split(","))
                .map(String::trim)
                .filter(header -> !header.isEmpty())
                .toList();
    }

    public record MimeTypeAndEncoding( //
               String mimeType, //
               String encoding //
    ) {

    }

}
