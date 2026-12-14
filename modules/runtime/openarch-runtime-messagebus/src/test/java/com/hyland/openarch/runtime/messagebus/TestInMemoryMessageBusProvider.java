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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

public class TestInMemoryMessageBusProvider {

    @Test
    public void testPublishesOnlyToConsumersOfSubscribedQueues() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        List<CloudEvent> queueAEvents = new ArrayList<>();
        List<CloudEvent> queueBEvents = new ArrayList<>();
        provider.registerConsumer("queue-a", queueAEvents::add);
        provider.registerConsumer("queue-b", queueBEvents::add);

        CloudEvent event = event("event-a");
        provider.publish("topic-a", event);

        assertEquals(List.of(event), queueAEvents);
        assertEquals(List.of(), queueBEvents);
    }

    @Test
    public void testPublishesWithOptionalTenantGroupWithoutChangingDelivery() {
        try (var provider = new InMemoryMessageBusProvider()) {
            provider.addTopicQueueSubscription("topic-a", "queue-a");
            List<CloudEvent> received = new ArrayList<>();
            provider.registerConsumer("queue-a", received::add);
            CloudEvent first = event("event-a");
            CloudEvent second = event("event-b");

            provider.publish("topic-a", first, "env-42", null);
            provider.publish("topic-a", second, null, null);

            assertEquals(List.of(first, second), received);
        }
    }

    @Test
    public void testDoesNotDeliverWhenTopicHasNoQueueSubscription() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        List<CloudEvent> received = new ArrayList<>();
        provider.registerConsumer("queue-a", received::add);

        provider.publish("topic-a", event("event-a"));

        assertEquals(List.of(), received);
    }

    @Test
    public void testUnregistersConsumer() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        List<CloudEvent> received = new ArrayList<>();
        Consumer<CloudEvent> consumer = received::add;
        provider.registerConsumer("queue-a", consumer);

        provider.unregisterConsumer("queue-a", consumer);
        CloudEvent event = event("event-a");
        provider.publish("topic-a", event);

        assertEquals(List.of(), received);
    }

    @Test
    public void testRemovesTopicQueueSubscription() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        List<CloudEvent> received = new ArrayList<>();
        provider.registerConsumer("queue-a", received::add);

        provider.removeTopicQueueSubscription("topic-a", "queue-a");
        provider.publish("topic-a", event("event-a"));

        assertEquals(List.of(), received);
    }

    private static CloudEvent event(String id) {
        return CloudEventBuilder.v1()
                .withId(id)
                .withType("test.event")
                .withSource(URI.create("urn:test"))
                .build();
    }

    @Test
    public void testKeepsOtherConsumersWhenOneIsUnregistered() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        List<CloudEvent> received = new ArrayList<>();
        Consumer<CloudEvent> first = received::add;
        Consumer<CloudEvent> second = received::add;
        provider.registerConsumer("queue-a", first);
        provider.registerConsumer("queue-a", second);
        provider.unregisterConsumer("queue-a", first);
        CloudEvent event = event("event-a");
        provider.publish("topic-a", event);
        assertEquals(List.of(event), received);
    }

    @Test
    public void testKeepsOtherQueueSubscriptionsWhenOneIsRemoved() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        provider.addTopicQueueSubscription("topic-a", "queue-b");
        List<CloudEvent> received = new ArrayList<>();
        provider.registerConsumer("queue-b", received::add);
        provider.removeTopicQueueSubscription("topic-a", "queue-a");
        CloudEvent event = event("event-a");
        provider.publish("topic-a", event);
        assertEquals(List.of(event), received);
    }

    @Test
    public void testCloseClearsSubscriptionsAndConsumers() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        List<CloudEvent> received = new ArrayList<>();
        provider.registerConsumer("queue-a", received::add);
        provider.close();
        provider.publish("topic-a", event("before-resubscribing"));
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        provider.publish("topic-a", event("after-resubscribing"));
        assertEquals(List.of(), received);
    }

    @Test
    public void testConcurrentSubscriptionAdditionAndLastRemovalPreserveNewQueue() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2);
                var provider = new InMemoryMessageBusProvider()) {
            List<CloudEvent> received = new ArrayList<>();
            provider.registerConsumer("new-queue", received::add);
            for (int i = 0; i < 10_000; i++) {
                provider.addTopicQueueSubscription("topic-a", "old-queue");
                runConcurrently(executor,
                        () -> provider.addTopicQueueSubscription("topic-a", "new-queue"),
                        () -> provider.removeTopicQueueSubscription("topic-a", "old-queue"));
                CloudEvent event = event("event-" + i);
                provider.publish("topic-a", event);
                assertEquals(List.of(event), received, "New queue must remain subscribed at iteration " + i);
                received.clear();
                provider.removeTopicQueueSubscription("topic-a", "new-queue");
            }
        }
    }

    @Test
    public void testConcurrentRegistrationAndLastRemovalPreserveNewConsumer() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2);
                var provider = new InMemoryMessageBusProvider()) {
            provider.addTopicQueueSubscription("topic-a", "queue-a");
            List<CloudEvent> received = new ArrayList<>();
            Consumer<CloudEvent> oldConsumer = _ -> {};
            Consumer<CloudEvent> newConsumer = received::add;
            for (int i = 0; i < 1_000; i++) {
                provider.registerConsumer("queue-a", oldConsumer);
                runConcurrently(executor,
                        () -> provider.registerConsumer("queue-a", newConsumer),
                        () -> provider.unregisterConsumer("queue-a", oldConsumer));
                CloudEvent event = event("event-" + i);
                provider.publish("topic-a", event);
                assertEquals(List.of(event), received, "New consumer must remain registered at iteration " + i);
                received.clear();
                provider.unregisterConsumer("queue-a", newConsumer);
            }
        }
    }

    private static void runConcurrently(ExecutorService executor, Runnable first, Runnable second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        var firstTask = executor.submit(() -> {
            ready.countDown();
            assertTrue(start.await(10, TimeUnit.SECONDS));
            first.run();
            return null;
        });
        var secondTask = executor.submit(() -> {
            ready.countDown();
            assertTrue(start.await(10, TimeUnit.SECONDS));
            second.run();
            return null;
        });
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        firstTask.get(10, TimeUnit.SECONDS);
        secondTask.get(10, TimeUnit.SECONDS);
    }

    @Test
    public void testServiceDelegatesPublishingAndConsumerRegistration() {
        try (var context = new AnnotationConfigApplicationContext(MessageBusAutoConfiguration.class)) {
            InMemoryMessageBusProvider provider = context.getBean(InMemoryMessageBusProvider.class);
            MessageBusService service = context.getBean(MessageBusService.class);
            provider.addTopicQueueSubscription("topic-a", "queue-a");
            List<CloudEvent> received = new ArrayList<>();
            Consumer<CloudEvent> consumer = received::add;
            service.registerConsumer("queue-a", consumer);
            CloudEvent event = event("event-a");
            service.publish("topic-a", event);
            service.unregisterConsumer("queue-a", consumer);
            service.publish("topic-a", event("event-b"));
            assertEquals(List.of(event), received);
            List<String> receivedPayloads = new ArrayList<>();
            Consumer<String> legacyConsumer = receivedPayloads::add;
            service.registerConsumer("queue-a", consumer, legacyConsumer);
            service.publish("topic-a", "legacy payload");
            service.publish("topic-a", "raw payload", Map.of(), null, false);
            assertEquals(List.of(event), received);
            assertEquals(List.of("legacy payload", "raw payload"), receivedPayloads);
            service.unregisterConsumer("queue-a", consumer, legacyConsumer);
            service.publish("topic-a", "after unregister");
            assertEquals(List.of("legacy payload", "raw payload"), receivedPayloads);
        }
    }

    @Test
    public void testRawPublishFailsWhenAQueueConsumerHasNoLegacyHandler() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();
        provider.addTopicQueueSubscription("topic-a", "queue-a");
        List<String> received = new ArrayList<>();
        provider.registerConsumer("queue-a", event -> {}, received::add);
        provider.registerConsumer("queue-a", event -> {});

        assertThrows(IllegalStateException.class,
                () -> provider.publish("topic-a", "raw payload", Map.of(), null, false));
        assertTrue(received.isEmpty());
    }

    @Test
    public void testRawFifoPublishRejectsDeduplicationMetadata() {
        InMemoryMessageBusProvider provider = new InMemoryMessageBusProvider();

        assertThrows(UnsupportedOperationException.class,
                () -> provider.publish("topic-a", "raw payload", Map.of(), "group", "deduplication-id", false));
    }
}
