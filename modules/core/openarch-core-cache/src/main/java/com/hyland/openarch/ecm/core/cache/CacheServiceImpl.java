/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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

import static com.hyland.openarch.ecm.core.cache.CacheDescriptor.DEFAULT_MAX_SIZE;
import static com.hyland.openarch.ecm.core.cache.CacheDescriptor.DEFAULT_TTL;
import static com.hyland.openarch.ecm.core.cache.CacheDescriptor.OPTION_MAX_SIZE;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import com.hyland.openarch.runtime.pubsub.AbstractPubSubBroker;
import com.hyland.openarch.runtime.pubsub.SerializableMessage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.runtime.pubsub.PubSubService;

import io.dropwizard.metrics5.MetricRegistry;

/**
 * Cache service implementation to manage cache
 *
 * @since 6.0
 */
public class CacheServiceImpl implements CacheService, AutoCloseable {

    private static final Logger log = LogManager.getLogger(CacheServiceImpl.class);

    /** @since 10.3 */
    public static final String XP_CACHES = "caches";

    /** @since 8.2 */
    public static final String DEFAULT_CACHE_ID = "default-cache";

    /** @since 9.3 */
    public static final String CACHE_INVAL_PUBSUB_TOPIC = "cacheinval";

    /** @since 11.5 */
    protected static final CacheDescriptor DEFAULT_CACHE_DESCRIPTOR = new CacheDescriptor(DEFAULT_CACHE_ID, null,
            DEFAULT_TTL, Map.of(OPTION_MAX_SIZE, String.valueOf(DEFAULT_MAX_SIZE)));

    // allows us to start caches registered programmatically through registerCache(name)
    protected boolean started;

    /** Currently registered caches. */
    protected final Map<String, CacheManagement> caches = new ConcurrentHashMap<>();

    /** Descriptors for caches registered programmatically . */
    protected final Map<String, CacheDescriptor> programmaticCaches = new ConcurrentHashMap<>();

    protected CachePubSubInvalidator invalidator;

    private final Map<String, CacheConfiguration> configurations;

    private final Supplier<MapRegistry> legacyRegistry;

    private final Supplier<ClusterService> clusterService;

    private final Supplier<PubSubService> pubSubService;

    private final MetricRegistry metricRegistry;

    private boolean closed;

    /** Legacy definitions and services are supplied lazily by the component adapter. */
    protected CacheServiceImpl(Supplier<MapRegistry> legacyRegistry, Supplier<ClusterService> clusterService,
            Supplier<PubSubService> pubSubService, MetricRegistry metricRegistry) {
        configurations = null;
        this.legacyRegistry = Objects.requireNonNull(legacyRegistry);
        this.clusterService = Objects.requireNonNull(clusterService);
        this.pubSubService = Objects.requireNonNull(pubSubService);
        this.metricRegistry = metricRegistry;
    }

    public CacheServiceImpl(Collection<CacheConfiguration> configurations, ClusterService clusterService,
            PubSubService pubSubService, MetricRegistry metricRegistry) {
        var byName = new HashMap<String, CacheConfiguration>();
        for (CacheConfiguration configuration : configurations) {
            if (byName.putIfAbsent(configuration.name(), configuration) != null) {
                throw new IllegalArgumentException("Duplicate cache: " + configuration.name());
            }
        }
        this.configurations = Map.copyOf(byName);
        this.legacyRegistry = null;
        ClusterService requiredClusterService = Objects.requireNonNull(clusterService);
        PubSubService requiredPubSubService = Objects.requireNonNull(pubSubService);
        this.clusterService = () -> requiredClusterService;
        this.pubSubService = () -> requiredPubSubService;
        this.metricRegistry = Objects.requireNonNull(metricRegistry);
    }

    private MapRegistry legacyRegistry() {
        return Objects.requireNonNull(legacyRegistry.get(), "No cache registry");
    }

    private CacheDescriptor configuredDescriptor(String name) {
        if (name == null) {
            return null;
        }
        if (configurations == null) {
            return legacyRegistry().<CacheDescriptor> getContribution(name).orElse(null);
        }
        CacheConfiguration configuration = configurations.get(name);
        return configuration == null ? null : configuration.descriptor();
    }

    private Collection<CacheDescriptor> configuredDescriptors() {
        return configurations == null ? legacyRegistry().getContributionValues()
                : configurations.values().stream().map(CacheConfiguration::descriptor).toList();
    }

    public static class CacheInvalidation implements SerializableMessage {

        protected static final String SEP = "/";

        public final String cacheName;

        public final String key;

        public CacheInvalidation(String name, String key) {
            this.cacheName = name;
            this.key = key;
        }

        @Override
        public void serialize(Writer writer) throws IOException {
            writer.write(cacheName);
            writer.write(SEP);
            writer.write(key);
        }

        public static CacheInvalidation deserialize(String string) throws IOException {
            String[] parts = string.split(SEP, 2);
            if (parts.length != 2) {
                throw new IOException("Invalid invalidation: " + string);
            }
            String cacheName = parts[0];
            String key = parts[1];
            return new CacheInvalidation(cacheName, key);
        }

        @Override
        public String toString() {
            return getClass().getSimpleName() + "(" + cacheName + "," + key + ")";
        }
    }

    public abstract static class AbstractCachePubSubInvalidator extends AbstractPubSubBroker<CacheInvalidation> {

        public static final String ALL_KEYS = "__ALL__";

        protected AbstractCachePubSubInvalidator(PubSubService pubSubService) {
            super(pubSubService);
        }

        @Override
        public CacheInvalidation deserialize(String message) throws IOException {
            return CacheInvalidation.deserialize(message);
        }

        public void sendInvalidation(String cacheName, String key) {
            log.debug("sendInvalidation {} {}", cacheName, key);
            sendMessage(new CacheInvalidation(cacheName, key));
        }

        public void sendInvalidationsAll(String cacheName) {
            sendMessage(new CacheInvalidation(cacheName, ALL_KEYS));
        }

        @Override
        public void receivedMessage(CacheInvalidation invalidation) {
            CacheManagement cache = (CacheManagement) getCache(invalidation.cacheName);
            log.debug("receivedMessage {} {}", invalidation.cacheName, invalidation.key);
            if (cache != null) {
                String key = invalidation.key;
                if (ALL_KEYS.equals(key)) {
                    cache.invalidateLocalAll();
                } else {
                    cache.invalidateLocal(key);
                }
            }
        }

        // for testability, we want an alternative implementation to return a test cache
        protected abstract Cache getCache(String name);
    }

    protected class CachePubSubInvalidator extends AbstractCachePubSubInvalidator {

        protected CachePubSubInvalidator(PubSubService pubSubService) {
            super(pubSubService);
        }

        @Override
        protected Cache getCache(String name) {
            return CacheServiceImpl.this.getCache(name);
        }
    }

    @Override
    public synchronized void registerCache(String name) {
        checkOpen();
        log.debug("registerCache {}", name);
        if (name == null || getCacheDescriptor(name) != null) {
            // cache already registered
            return;
        }
        CacheDescriptor defaultDescriptor = configuredDescriptor(DEFAULT_CACHE_ID);
        if (defaultDescriptor == null) {
            defaultDescriptor = DEFAULT_CACHE_DESCRIPTOR;
        }
        CacheDescriptor descriptor = new CacheDescriptor(name, defaultDescriptor.getKlass(), defaultDescriptor.getTTL(),
                defaultDescriptor.getOptions());
        programmaticCaches.put(name, descriptor);
        // start if needed
        maybeStart(name, descriptor);
    }

    public synchronized void start() {
        checkOpen();
        if (started) {
            throw new IllegalStateException("Cache service is already started");
        }
        try {
            ClusterService service = clusterService.get();
            if (service.isEnabled()) {
                String nodeId = service.getNodeId();
                invalidator = new CachePubSubInvalidator(pubSubService.get());
                invalidator.initialize(CACHE_INVAL_PUBSUB_TOPIC, nodeId);
                log.info("Registered cache invalidator for node: {}", nodeId);
            } else {
                log.info("Not registering a cache invalidator because clustering is not enabled");
            }
            configuredDescriptors().stream()
                                   .filter(c -> !programmaticCaches.containsKey(c.getName()))
                                   .forEach(this::startCacheDescriptor);
            programmaticCaches.values().forEach(this::startCacheDescriptor);
            started = true;
        } catch (RuntimeException e) {
            try {
                stop();
            } catch (RuntimeException stopFailure) {
                e.addSuppressed(stopFailure);
            }
            throw e;
        }
    }

    /** Creates and starts the cache. */
    protected void startCacheDescriptor(CacheDescriptor desc) {
        CacheManagement cache;
        if (configurations != null) {
            CacheConfiguration definition = configurations.get(desc.name);
            if (definition == null) {
                definition = configurations.get(DEFAULT_CACHE_ID);
            }
            cache = definition == null ? new InMemoryCacheImpl(desc)
                    : Objects.requireNonNull(definition.factory().apply(desc), "Cache factory returned null: " + desc.name);
        } else if (desc.klass == null) {
            cache = new InMemoryCacheImpl(desc); // default cache implementation
        } else {
            try {
                cache = desc.klass.getConstructor(CacheDescriptor.class).newInstance(desc);
            } catch (ReflectiveOperationException e) {
                throw new RepositoryException("Failed to instantiate class: " + desc.klass + " for cache: " + desc.name, e);
            }
        }
        try {
            cache = new CacheAttributesChecker(cache);
            cache = metricRegistry == null ? new CacheMetrics(cache) : new CacheMetrics(cache, metricRegistry);
            if (invalidator != null && desc.isClusterInvalidationEnabled()) {
                cache = new CacheInvalidator(cache, invalidator);
            }
            cache.start();
            caches.put(desc.name, cache);
        } catch (RuntimeException e) {
            try {
                cache.stop();
            } catch (RuntimeException stopFailure) {
                e.addSuppressed(stopFailure);
            }
            throw e;
        }
    }

    public synchronized void stop() {
        var failures = new ArrayList<RuntimeException>();
        if (invalidator != null) {
            try {
                invalidator.close();
            } catch (RuntimeException e) {
                failures.add(e);
            } finally {
                invalidator = null;
            }
        }
        for (CacheManagement cache : caches.values()) {
            try {
                cache.stop();
            } catch (RuntimeException e) {
                failures.add(e);
            }
        }
        caches.clear();
        programmaticCaches.clear();
        started = false;
        if (!failures.isEmpty()) {
            var failure = new RepositoryException("Cache shutdown failed", failures.getFirst());
            failures.stream().skip(1).forEach(failure::addSuppressed);
            throw failure;
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        stop();
    }

    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("Cache service is closed");
        }
    }

    protected void maybeStart(String name, CacheDescriptor descriptor) {
        if (!started) {
            // cache will be started by start()
            return;
        }
        // stop previous
        CacheManagement cache = caches.get(name);
        if (cache != null) {
            cache.stop();
        }
        // start new one
        startCacheDescriptor(descriptor);
    }

    // --------------- API ---------------

    @Override
    public Cache getCache(String name) {
        return caches.get(name);
    }

    /**
     * @since 9.3
     */
    public CacheDescriptor getCacheDescriptor(String name) {
        CacheDescriptor desc = programmaticCaches.get(name);
        if (desc != null) {
            return desc;
        }
        return configuredDescriptor(name);
    }

}
