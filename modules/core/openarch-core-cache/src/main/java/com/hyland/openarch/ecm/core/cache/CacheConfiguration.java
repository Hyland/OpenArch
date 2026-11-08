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

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Immutable cache definition; the factory may capture constructor-injected backend dependencies. */
public record CacheConfiguration(String name, long ttl, Map<String, String> options, boolean clusterInvalidation,
        Function<CacheBackendConfiguration, ? extends CacheManagement> factory) {

    public CacheConfiguration {
        Objects.requireNonNull(name, "Cache name must not be null");
        Objects.requireNonNull(factory, "Cache factory must not be null");
        options = Map.copyOf(options);
        if (ttl < 0) {
            throw new IllegalArgumentException("Cache TTL must not be negative");
        }
    }

    public CacheConfiguration(String name, long ttl, Map<String, String> options) {
        this(name, ttl, options, true, InMemoryCacheImpl::new);
    }

    CacheBackendConfiguration descriptor() {
        var descriptor = new CacheBackendConfiguration(name, null, ttl, options);
        descriptor.clusterInvalidation = clusterInvalidation;
        return descriptor;
    }
}
