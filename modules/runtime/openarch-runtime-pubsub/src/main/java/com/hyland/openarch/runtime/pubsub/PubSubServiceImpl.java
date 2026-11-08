/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.runtime.pubsub;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

/**
 * Implementation for the Publish/Subscribe Service.
 *
 * @since 9.1
 */
public class PubSubServiceImpl implements PubSubService {

    /** The currently-configured provider. */
    protected volatile PubSubProvider provider;

    private final Supplier<? extends PubSubProvider> providerFactory;

    private volatile boolean closed;

    public PubSubServiceImpl() {
        this(MemPubSubProvider::new);
    }

    public PubSubServiceImpl(Supplier<? extends PubSubProvider> providerFactory) {
        this.providerFactory = Objects.requireNonNull(providerFactory);
    }

    /** List of subscribers for each topic. */
    protected Map<String, List<BiConsumer<String, String>>> subscribers = new ConcurrentHashMap<>();

    @PreDestroy
    public synchronized void close() {
        closed = true;
        try {
            stop();
        } finally {
            subscribers.clear();
        }
    }

    @PostConstruct
    public synchronized void start() {
        checkOpen();
        if (provider != null) {
            throw new IllegalStateException("Publish/subscribe service is already started");
        }
        PubSubProvider candidate = Objects.requireNonNull(providerFactory.get(), "PubSub provider factory returned null");
        try {
            candidate.initialize(subscribers);
        } catch (RuntimeException e) {
            try {
                candidate.close();
            } catch (RuntimeException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
        provider = candidate;
    }

    public synchronized void stop() {
        PubSubProvider current = provider;
        provider = null;
        if (current != null) {
            current.close();
        }
    }

    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("Publish/subscribe service is closed");
        }
    }

    // ===== delegation to actual implementation =====

    @Override
    public void publish(String topic, String message) {
        checkOpen();
        PubSubProvider current = provider;
        if (current == null) {
            throw new IllegalStateException("Publish/subscribe service is not started");
        }
        current.publish(topic, message);
    }

    @Override
    public void registerSubscriber(String topic, BiConsumer<String, String> subscriber) {
        checkOpen();
        subscribers.computeIfAbsent(topic, k -> new CopyOnWriteArrayList<>()).add(subscriber);
    }

    @Override
    public void unregisterSubscriber(String topic, BiConsumer<String, String> subscriber) {
        checkOpen();
        // use computeIfAbsent also for removal to avoid thread-safety issues
        subscribers.computeIfAbsent(topic, k -> new CopyOnWriteArrayList<>()).remove(subscriber);
    }

    @Override
    public PubSubProvider getProvider() {
        return provider;
    }
}
