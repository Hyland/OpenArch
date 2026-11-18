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
package com.hyland.openarch.runtime.httpclient;

import java.util.function.Function;

import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;

/**
 * Creates HTTP client builders with the shared retry, timeout and connection-pool policies.
 * Supply the receiving owner's property lookup; {@code null} explicitly selects built-in defaults.
 */
public final class HttpClientBuilderFactory {

    private HttpClientBuilderFactory() {
    }

    public static HttpClientBuilder custom(Function<String, String> properties) {
        return RepositoryRetryHandler.withProperties(properties).configure(HttpClients.custom());
    }

    public static HttpClientBuilder customWithoutRetryResponses(Function<String, String> properties) {
        return RepositoryRetryHandler.withProperties(properties).configure(HttpClients.custom(), false);
    }

    public static HttpClientBuilder customWithNonIdempotentResponseRetries(Function<String, String> properties) {
        return RepositoryRetryHandler.withRetryNonIdempotentResponses(properties).configure(HttpClients.custom());
    }
}
