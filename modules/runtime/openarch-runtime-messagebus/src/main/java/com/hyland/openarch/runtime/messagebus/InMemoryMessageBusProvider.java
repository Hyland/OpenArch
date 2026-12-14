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
package com.hyland.openarch.runtime.messagebus;

import io.cloudevents.CloudEvent;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * In-memory Message Bus provider for local use and tests.
 * <p>
 * Unlike production providers, this provider needs topic-to-queue subscriptions to be declared in-process.
 */
public class InMemoryMessageBusProvider implements MessageBusService, AutoCloseable {

    private record Registration(Consumer<CloudEvent> consumer, Consumer<String> legacyConsumer) {
    }

    private final Map<String, Set<String>> queuesByTopic = new ConcurrentHashMap<>();

    private final Map<String, List<Registration>> consumersByQueue = new ConcurrentHashMap<>();

    /**
     * Adds an in-memory topic-to-queue subscription.
     *
     * @param topic the topic name
     * @param queue the queue name
     */
    public void addTopicQueueSubscription(String topic, String queue) {
        Objects.requireNonNull(topic);
        Objects.requireNonNull(queue);
        queuesByTopic.compute(topic, (key, queues) -> {
            if (queues == null) {
                queues = ConcurrentHashMap.newKeySet();
            }
            queues.add(queue);
            return queues;
        });
    }

    /**
     * Removes an in-memory topic-to-queue subscription.
     *
     * @param topic the topic name
     * @param queue the queue name
     */
    public void removeTopicQueueSubscription(String topic, String queue) {
        Objects.requireNonNull(topic);
        Objects.requireNonNull(queue);
        queuesByTopic.computeIfPresent(topic, (key, queues) -> {
            queues.remove(queue);
            return queues.isEmpty() ? null : queues;
        });
    }

    @Override
    public void publish(String topic, CloudEvent event) {
        Objects.requireNonNull(topic);
        Objects.requireNonNull(event);
        Set<String> queues = queuesByTopic.get(topic);
        if (queues == null) {
            return;
        }
        for (String queue : queues) {
            List<Registration> consumers = consumersByQueue.get(queue);
            if (consumers != null) {
                consumers.forEach(registration -> registration.consumer().accept(event));
            }
        }
    }

    /** Tenant groups do not affect in-memory delivery; FIFO deduplication remains unsupported. */
    @Override
    public void publish(String topic, CloudEvent event, String messageGroupId, String messageDeduplicationId) {
        if (messageDeduplicationId != null) {
            throw new UnsupportedOperationException("In-memory MessageBus does not support deduplication");
        }
        publish(topic, event);
    }

    @Override
    public void publish(String topic, String message, Map<String, String> messageAttributes, String messageGroupId,
            boolean throwOnError) {
        Objects.requireNonNull(topic);
        Objects.requireNonNull(message);
        Objects.requireNonNull(messageAttributes);
        Set<String> queues = queuesByTopic.get(topic);
        if (queues == null) {
            return;
        }
        for (String queue : queues) {
            List<Registration> consumers = consumersByQueue.get(queue);
            if (consumers == null || consumers.isEmpty()) {
                continue;
            }
            List<Registration> registrations = List.copyOf(consumers);
            if (registrations.stream().anyMatch(registration -> registration.legacyConsumer() == null)) {
                throw new IllegalStateException("Legacy message received without a fallback on logical queue " + queue);
            }
            registrations.forEach(registration -> registration.legacyConsumer().accept(message));
        }
    }

    @Override
    public void publish(String topic, String message, Map<String, String> messageAttributes, String messageGroupId,
            String messageDeduplicationId, boolean throwOnError) {
        if (messageDeduplicationId != null) {
            throw new UnsupportedOperationException("In-memory MessageBus does not support deduplication");
        }
        publish(topic, message, messageAttributes, messageGroupId, throwOnError);
    }

    @Override
    public void registerConsumer(String queue, Consumer<CloudEvent> consumer) {
        Objects.requireNonNull(queue);
        Objects.requireNonNull(consumer);
        register(queue, new Registration(consumer, null));
    }

    @Override
    public void registerConsumer(String queue, Consumer<CloudEvent> consumer, Consumer<String> legacyConsumer) {
        register(queue, new Registration(Objects.requireNonNull(consumer), Objects.requireNonNull(legacyConsumer)));
    }

    private void register(String queue, Registration registration) {
        Objects.requireNonNull(queue);
        consumersByQueue.compute(queue, (key, consumers) -> {
            if (consumers == null) {
                consumers = new CopyOnWriteArrayList<>();
            }
            consumers.add(registration);
            return consumers;
        });
    }

    @Override
    public void unregisterConsumer(String queue, Consumer<CloudEvent> consumer) {
        Objects.requireNonNull(queue);
        Objects.requireNonNull(consumer);
        unregister(queue, new Registration(consumer, null));
    }

    @Override
    public void unregisterConsumer(String queue, Consumer<CloudEvent> consumer, Consumer<String> legacyConsumer) {
        unregister(queue, new Registration(Objects.requireNonNull(consumer), Objects.requireNonNull(legacyConsumer)));
    }

    private void unregister(String queue, Registration registration) {
        Objects.requireNonNull(queue);
        consumersByQueue.computeIfPresent(queue, (key, consumers) -> {
            consumers.remove(registration);
            return consumers.isEmpty() ? null : consumers;
        });
    }

    @Override
    public void close() {
        queuesByTopic.clear();
        consumersByQueue.clear();
    }
}
