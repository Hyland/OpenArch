/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.transientstore;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.blob.GCAlreadyStartedException;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreProvider;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.runtime.RuntimeMessage.Level;
import com.hyland.openarch.runtime.RuntimeMessage;
import com.hyland.openarch.runtime.RuntimeMessage.Source;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.ecm.core.api.RepositoryException;

/**
 * Owns transient-store providers independently of XML registration.
 *
 * @since 7.2
 */
public class TransientStorageComponent implements TransientStoreService, AutoCloseable {

    private static final Logger log = LogManager.getLogger(TransientStorageComponent.class);

    protected Map<String, TransientStoreProvider> stores = new HashMap<>();

    public static final String EP_STORE = "store";

    public static final String DEFAULT_STORE_NAME = "default";

    private static final String COMPONENT_NAME = "com.hyland.openarch.ecm.core.transientstore.TransientStorageComponent";

    private final Map<String, TransientStoreConfiguration> configurations;

    private boolean closed;

    /** Legacy construction path. Native contexts provide immutable definition snapshots and provider factories. */
    public TransientStorageComponent() {
        configurations = null;
    }

    public TransientStorageComponent(Collection<TransientStoreConfiguration> configurations) {
        var byName = new HashMap<String, TransientStoreConfiguration>();
        for (TransientStoreConfiguration configuration : configurations) {
            if (byName.putIfAbsent(configuration.name(), configuration) != null) {
                throw new IllegalArgumentException("Duplicate transient store: " + configuration.name());
            }
        }
        this.configurations = Map.copyOf(byName);
    }

    private MapRegistry legacyRegistry() {
        return Framework.getRuntime().getComponentManager()
                        .<MapRegistry> getExtensionPointRegistry(COMPONENT_NAME, EP_STORE)
                        .orElseThrow(() -> new IllegalStateException("No transient store registry"));
    }

    private Optional<TransientStoreConfig> descriptor(String name) {
        if (configurations == null) {
            return legacyRegistry().getContribution(name);
        }
        var configuration = configurations.get(name);
        return configuration == null ? Optional.empty() : Optional.of(configuration.descriptor());
    }

    private Collection<TransientStoreConfig> descriptors() {
        return configurations == null ? legacyRegistry().getContributionValues()
                : configurations.values().stream().map(TransientStoreConfiguration::descriptor).toList();
    }

    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("Transient store service is closed");
        }
    }

    @Override
    public synchronized TransientStore getStore(String name) {
        checkOpen();
        Objects.requireNonNull(name, "Transient store name cannot be null");
        TransientStore store = stores.get(name);
        if (store == null) {
            TransientStoreConfig descriptor;
            Optional<TransientStoreConfig> optDescriptor = descriptor(name);
            if (optDescriptor.isEmpty()) {
                // instantiate a copy of the default descriptor
                descriptor = new TransientStoreConfig(getDefaultDescriptor()); // copy
                descriptor.name = name; // set new name in copy
            } else if (!DEFAULT_STORE_NAME.equals(name)) {
                // make sure descriptor inherits config from default
                descriptor = getDefaultDescriptor().merge(optDescriptor.get());
            } else {
                descriptor = optDescriptor.get();
            }
            TransientStoreProvider provider;
            Supplier<? extends TransientStoreProvider> factory = factory(name, optDescriptor.orElse(null));
            if (factory != null) {
                provider = Objects.requireNonNull(factory.get(), "Transient store factory returned null: " + name);
            } else {
                if (configurations != null && descriptor.implClass == null
                        && (descriptor.getDataDir() == null || descriptor.getDataDir().isBlank())) {
                    throw new RepositoryException(
                            "Native transient store requires a provider factory or explicit implementation/path: " + name);
                }
                try {
                    Class<? extends TransientStoreProvider> klass = descriptor.implClass;
                    if (klass == null) {
                        klass = SimpleTransientStore.class;
                    }
                    provider = klass.getDeclaredConstructor().newInstance();
                } catch (ReflectiveOperationException e) {
                    throw new RepositoryException("Cannot create transient store: " + name, e);
                }
            }
            try {
                provider.init(descriptor);
            } catch (RuntimeException e) {
                try {
                    provider.shutdown();
                } catch (RuntimeException shutdownFailure) {
                    e.addSuppressed(shutdownFailure);
                }
                throw e;
            }
            stores.put(name, provider);
            store = provider;
        }
        return store;
    }

    private Supplier<? extends TransientStoreProvider> factory(String name, TransientStoreConfig descriptor) {
        if (configurations == null) {
            return null;
        }
        var configuration = configurations.get(name);
        if (configuration != null && configuration.factory() != null) {
            return configuration.factory();
        }
        if (!DEFAULT_STORE_NAME.equals(name) && (descriptor == null || descriptor.implClass == null)) {
            var defaults = configurations.get(DEFAULT_STORE_NAME);
            return defaults == null ? null : defaults.factory();
        }
        return null;
    }

    protected TransientStoreConfig getDefaultDescriptor() {
        Optional<TransientStoreConfig> descriptor = descriptor(DEFAULT_STORE_NAME);
        if (descriptor.isEmpty()) {
            if (configurations != null) {
                throw new IllegalStateException("Missing configuration for default transient store");
            }
            // TODO make this a hard error
            String message = "Missing configuration for default transient store, using in-memory";
            log.warn(message);
            Framework.getRuntime().getMessageHandler()
                     .addMessage(new RuntimeMessage(Level.WARNING, message, Source.COMPONENT, COMPONENT_NAME));
            // use in-memory store
            return new TransientStoreConfig(DEFAULT_STORE_NAME);
        }
        return descriptor.get();
    }

    @Override
    public void doGC() {
        log.debug("Starting transient storage garbage collection");
        snapshotStores().forEach(provider -> {
            try {
                provider.doGC();
            } catch (GCAlreadyStartedException e) {
                log.debug("Garbage collection already started for store, skipping: {}", e.getMessage());
            } catch (Exception e) {
                log.error("Error during garbage collection for store", e);
            }
        });
        log.debug("Completed transient storage garbage collection");
    }

    public synchronized void start() {
        checkOpen();
        try {
            getStore(DEFAULT_STORE_NAME);
            descriptors().forEach(desc -> getStore(desc.getId()));
        } catch (RuntimeException e) {
            try {
                stop();
            } catch (RuntimeException shutdownFailure) {
                e.addSuppressed(shutdownFailure);
            }
            throw e;
        }
    }

    public synchronized void stop() {
        var failures = new ArrayList<RuntimeException>();
        stores.values().forEach(provider -> {
            try {
                provider.shutdown();
            } catch (RuntimeException e) {
                failures.add(e);
            }
        });
        stores.clear();
        if (!failures.isEmpty()) {
            var failure = new RepositoryException("Transient store shutdown failed", failures.getFirst());
            failures.stream().skip(1).forEach(failure::addSuppressed);
            throw failure;
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        stop();
    }

    private synchronized List<TransientStoreProvider> snapshotStores() {
        return List.copyOf(stores.values());
    }

    public void cleanUpStores() {
        snapshotStores().forEach(TransientStoreProvider::removeAll);
    }

}
