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

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import jakarta.annotation.PreDestroy;

/**
 * Key/value service independent of component registration and lifecycle.
 */
public class DefaultKeyValueService implements KeyValueService {

    public static final String DEFAULT_STORE_ID = "default";

    private final Map<String, KeyValueStoreConfiguration> configurations;

    private final Map<String, KeyValueStoreProvider> providers = new HashMap<>();

    private boolean closed;

    public DefaultKeyValueService(Collection<KeyValueStoreConfiguration> configurations) {
        Map<String, KeyValueStoreConfiguration> byName = new HashMap<>();
        for (KeyValueStoreConfiguration configuration : configurations) {
            if (byName.putIfAbsent(configuration.name(), configuration) != null) {
                throw new IllegalArgumentException("Duplicate key/value store configuration: " + configuration.name());
            }
        }
        this.configurations = Map.copyOf(byName);
    }

    @Override
    public synchronized KeyValueStore getKeyValueStore(String name) {
        Objects.requireNonNull(name, "Store name must not be null");
        if (closed) {
            throw new IllegalStateException("Key/value service is closed");
        }
        KeyValueStoreProvider provider = providers.get(name);
        if (provider == null) {
            KeyValueStoreConfiguration configuration = configurations.get(name);
            if (configuration == null) {
                configuration = configurations.get(DEFAULT_STORE_ID);
            }
            if (configuration == null) {
                throw new IllegalStateException("Missing configuration for default key/value store");
            }
            provider = createProvider(name, configuration);
            providers.put(name, provider);
        }
        return provider;
    }

    private KeyValueStoreProvider createProvider(String name, KeyValueStoreConfiguration configuration) {
        KeyValueStoreProvider provider = Objects.requireNonNull(configuration.providerFactory().get(),
                "Provider factory must not return null for store: " + name);
        // Keep the existing provider SPI while configuration and ownership move out of the XML runtime.
        KeyValueStoreProviderConfiguration descriptor = new KeyValueStoreProviderConfiguration();
        descriptor.name = name;
        descriptor.klass = provider.getClass();
        descriptor.namespace = configuration.name().equals(name) ? configuration.namespace() : name;
        descriptor.properties.putAll(configuration.properties());
        descriptor.transactional = configuration.transactional();
        try {
            provider.initialize(descriptor);
        } catch (RuntimeException e) {
            try {
                provider.close();
            } catch (RuntimeException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
        return provider;
    }

    /** Snapshot of instantiated providers, without creating unused stores. */
    public synchronized Map<String, KeyValueStoreProvider> getKeyValueStores() {
        return Map.copyOf(providers);
    }

    @PreDestroy
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        RuntimeException failure = null;
        for (Map.Entry<String, KeyValueStoreProvider> entry : providers.entrySet()) {
            try {
                entry.getValue().close();
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = new IllegalStateException("Failed to close key/value store: " + entry.getKey(), e);
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        providers.clear();
        if (failure != null) {
            throw failure;
        }
    }
}
