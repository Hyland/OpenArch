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
package com.hyland.openarch.runtime.kv;

import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Immutable configuration of a named store. The factory must return a fresh, uninitialized provider on each call.
 * Providers are created lazily and owned by the service, not by the factory.
 */
public record KeyValueStoreConfiguration(String name, Supplier<? extends KeyValueStoreProvider> providerFactory,
        String namespace, Map<String, String> properties, boolean transactional) {

    public KeyValueStoreConfiguration {
        Objects.requireNonNull(name, "Store name must not be null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Store name must not be blank");
        }
        Objects.requireNonNull(providerFactory, "Provider factory must not be null");
        properties = Map.copyOf(properties);
    }

    public KeyValueStoreConfiguration(String name, Supplier<? extends KeyValueStoreProvider> providerFactory) {
        this(name, providerFactory, null, Map.of(), false);
    }
}
