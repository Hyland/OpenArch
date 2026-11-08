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

import static com.hyland.openarch.ecm.core.cache.CacheBackendConfiguration.DEFAULT_MAX_SIZE;
import static com.hyland.openarch.ecm.core.cache.CacheBackendConfiguration.DEFAULT_TTL;
import static com.hyland.openarch.ecm.core.cache.CacheBackendConfiguration.OPTION_MAX_SIZE;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import com.hyland.openarch.runtime.pubsub.AbstractPubSubBroker;
import com.hyland.openarch.runtime.pubsub.SerializableMessage;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.pubsub.PubSubService;

import io.dropwizard.metrics5.MetricRegistry;

/**
 * Cache service implementation to manage cache
 *
 * @since 6.0
 */
public class CacheServiceImpl implements CacheService {

    private static final Logger log = LogManager.getLogger(CacheServiceImpl.class);

    /** @since 8.2 */
    public static final String DEFAULT_CACHE_ID = "default-cache";

    /** @since 9.3 */
    public static final String CACHE_INVAL_PUBSUB_TOPIC = "cacheinval";

    /** @since 11.5 */
    protected static final CacheBackendConfiguration DEFAULT_CACHE_DESCRIPTOR = new CacheBackendConfiguration(DEFAULT_CACHE_ID, null,
            DEFAULT_TTL, Map.of(OPTION_MAX_SIZE, String.valueOf(DEFAULT_MAX_SIZE)));

    // allows us to start caches registered programmatically through registerCache(name)
    protected boolean started;

    /** Currently registered caches. */
    protected final Map<String, CacheManagement> caches = new ConcurrentHashMap<>();

    /** Descriptors for caches registered programmatically . */
    protected final Map<String, CacheBackendConfiguration> programmaticCaches = new ConcurrentHashMap<>();

    protected CachePubSubInvalidator invalidator;

    private final Map<String, CacheConfiguration> configurations;

    private final ClusterService clusterService;

    private final PubSubService pubSubService;

    private final MetricRegistry metricRegistry;

    private boolean closed;

    public CacheServiceImpl(Collection<CacheConfiguration> configurations, ClusterService clusterService,
            PubSubService pubSubService, MetricRegistry metricRegistry) {
        var byName = new HashMap<String, CacheConfiguration>();
        for (CacheConfiguration configuration : configurations) {
            if (byName.putIfAbsent(configuration.name(), configuration) != null) {
                throw new IllegalArgumentException("Duplicate cache: " + configuration.name());
            }
        }
        this.configurations = Map.copyOf(byName);
        this.clusterService = Objects.requireNonNull(clusterService);
        this.pubSubService = Objects.requireNonNull(pubSubService);
        this.metricRegistry = Objects.requireNonNull(metricRegistry);
    }

    private CacheBackendConfiguration configuredDescriptor(String name) {
        if (name == null) {
            return null;
        }
        CacheConfiguration configuration = configurations.get(name);
        return configuration == null ? null : configuration.descriptor();
    }

    private Collection<CacheBackendConfiguration> configuredDescriptors() {
        return configurations.values().stream().map(CacheConfiguration::descriptor).toList();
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
        if (name == null || getCacheBackendConfiguration(name) != null) {
            // cache already registered
            return;
        }
        CacheBackendConfiguration defaultDescriptor = configuredDescriptor(DEFAULT_CACHE_ID);
        if (defaultDescriptor == null) {
            defaultDescriptor = DEFAULT_CACHE_DESCRIPTOR;
        }
        CacheBackendConfiguration descriptor = new CacheBackendConfiguration(name, defaultDescriptor.getKlass(), defaultDescriptor.getTTL(),
                defaultDescriptor.getOptions());
        programmaticCaches.put(name, descriptor);
        // start if needed
        maybeStart(name, descriptor);
    }

    @PostConstruct
    public synchronized void start() {
        checkOpen();
        if (started) {
            throw new IllegalStateException("Cache service is already started");
        }
        try {
            ClusterService service = clusterService;
            if (service.isEnabled()) {
                String nodeId = service.getNodeId();
                invalidator = new CachePubSubInvalidator(pubSubService);
                invalidator.initialize(CACHE_INVAL_PUBSUB_TOPIC, nodeId);
                log.info("Registered cache invalidator for node: {}", nodeId);
            } else {
                log.info("Not registering a cache invalidator because clustering is not enabled");
            }
            configuredDescriptors().stream()
                                   .filter(c -> !programmaticCaches.containsKey(c.getName()))
                                   .forEach(this::startCacheBackendConfiguration);
            programmaticCaches.values().forEach(this::startCacheBackendConfiguration);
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
    protected void startCacheBackendConfiguration(CacheBackendConfiguration desc) {
        CacheManagement cache;
        CacheConfiguration definition = configurations.get(desc.name);
        if (definition == null) {
            definition = configurations.get(DEFAULT_CACHE_ID);
        }
        cache = definition == null ? new InMemoryCacheImpl(desc)
                : Objects.requireNonNull(definition.factory().apply(desc), "Cache factory returned null: " + desc.name);
        try {
            cache = new CacheAttributesChecker(cache);
            cache = new CacheMetrics(cache, metricRegistry);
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

    @PreDestroy
    public synchronized void close() {
        closed = true;
        stop();
    }

    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("Cache service is closed");
        }
    }

    protected void maybeStart(String name, CacheBackendConfiguration descriptor) {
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
        startCacheBackendConfiguration(descriptor);
    }

    // --------------- API ---------------

    @Override
    public Cache getCache(String name) {
        return caches.get(name);
    }

    /**
     * @since 9.3
     */
    public CacheBackendConfiguration getCacheBackendConfiguration(String name) {
        CacheBackendConfiguration desc = programmaticCaches.get(name);
        if (desc != null) {
            return desc;
        }
        return configuredDescriptor(name);
    }

}
