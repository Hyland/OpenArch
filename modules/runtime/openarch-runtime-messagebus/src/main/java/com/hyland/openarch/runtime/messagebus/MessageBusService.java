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

import java.util.Map;
import java.util.function.Consumer;

/**
 * Publishes messages to topics and registers CloudEvent handlers for queues.
 * <p>
 * Topic-to-queue routing is configured by the messaging infrastructure, not this service.
 */
public interface MessageBusService {

    /**
     * Publishes a CloudEvent to a topic.
     * For AWS FIFO topics, use the overload accepting explicit group and deduplication IDs.
     *
     * @param topic the topic name
     * @param event the event to publish
     */
    void publish(String topic, CloudEvent event);

    /**
     * Publishes a CloudEvent with explicit message group and deduplication metadata.
     * On AWS standard topics, a group ID identifies the tenant for subscribed SQS standard fair queues;
     * omit the deduplication ID. It does not impose ordering.
     * AWS FIFO topics require both IDs, even when content-based deduplication is enabled. IDs must contain
     * 1-128 printable, non-space ASCII characters. Reuse the deduplication ID when retrying the same message;
     * use a distinct ID for each intended message. AWS standard topics do not accept deduplication IDs.
     * Invalid or missing FIFO metadata is rejected synchronously, before publishing.
     * Implementations without FIFO support may throw {@link UnsupportedOperationException}.
     *
     * @param topic the topic name
     * @param event the event to publish
     * @param messageGroupId the tenant group for standard topics, or the ordering group for FIFO topics
     * @param messageDeduplicationId the message's deduplication ID
     */
    default void publish(String topic, CloudEvent event, String messageGroupId, String messageDeduplicationId) {
        throw new UnsupportedOperationException("This MessageBus does not support FIFO publishing");
    }

    /**
     * Publishes a raw message to a topic without message attributes or a message group.
     * For AWS FIFO topics, use the overload accepting explicit group and deduplication IDs.
     * <p>
     * This is a temporary compatibility API for publishers that have not migrated to CloudEvents.
     * Deprecate and remove it once all publishers use CloudEvents.
     * Implementations that do not support raw messages may throw {@link UnsupportedOperationException}.
     *
     * @param topic the topic name
     * @param message the raw message
     */
    default void publish(String topic, String message) {
        publish(topic, message, Map.of(), null, false);
    }

    /**
     * Publishes a raw message with transport metadata.
     * This overload does not supply a deduplication ID and therefore cannot publish to AWS FIFO topics.
     * Use the overload accepting both IDs for FIFO topics.
     * <p>
     * This is a temporary compatibility API for publishers that have not migrated to CloudEvents.
     * Deprecate and remove it once all publishers use CloudEvents.
     * Providers that do not support raw messages may throw {@link UnsupportedOperationException}.
     *
     * @param topic the topic name
     * @param message the raw message
     * @param messageAttributes string-valued message attributes
     * @param messageGroupId optional FIFO message group ID
     * @param throwOnError whether synchronous message-size errors should be thrown
     */
    void publish(String topic, String message, Map<String, String> messageAttributes, String messageGroupId,
            boolean throwOnError);

    /**
     * Publishes a raw message with transport metadata and an explicit FIFO deduplication ID.
     * The FIFO validation and retry rules of {@link #publish(String, CloudEvent, String, String)} apply.
     * <p>
     * Temporary compatibility API: deprecate and remove once all publishers use CloudEvents.
     * Implementations without raw-message or FIFO support may throw {@link UnsupportedOperationException}.
     *
     * @param topic the topic name
     * @param message the raw message
     * @param messageAttributes string-valued message attributes
     * @param messageGroupId the ordering group
     * @param messageDeduplicationId the message's deduplication ID
     * @param throwOnError whether synchronous message-size errors should be thrown
     */
    default void publish(String topic, String message, Map<String, String> messageAttributes, String messageGroupId,
            String messageDeduplicationId, boolean throwOnError) {
        throw new UnsupportedOperationException("This MessageBus does not support raw FIFO publishing");
    }

    /**
     * Registers a consumer for a queue.
     * This registration accepts CloudEvents only; legacy messages are not acknowledged by the AWS provider.
     *
     * @param queue the queue name
     * @param consumer the consumer that receives events from the queue
     */
    void registerConsumer(String queue, Consumer<CloudEvent> consumer);

    /**
     * Registers a CloudEvent handler with an explicit fallback for legacy raw messages.
     * The fallback receives the original payload, without the SNS envelope. JSON objects containing
     * {@code specversion}, or all of {@code id}, {@code source} and {@code type}, are validated as CloudEvents.
     * Malformed JSON objects/arrays and invalid CloudEvent envelopes are rejected, not routed to the fallback.
     * AWS messages are acknowledged only after all registered handlers succeed;
     * every registration on the queue must support legacy messages before they can be processed.
     * Delivery is at-least-once: handlers must tolerate retries, including when another handler fails.
     * <p>
     * Temporary rolling-upgrade compatibility: deprecate and remove this overload once publishers use CloudEvents
     * and legacy queue backlogs have drained. Deploy compatible consumers before switching publishers.
     * Implementations without legacy consumption support may throw {@link UnsupportedOperationException}.
     *
     * @param queue the queue name
     * @param consumer the CloudEvent handler
     * @param legacyConsumer the non-null legacy raw-message handler
     */
    default void registerConsumer(String queue, Consumer<CloudEvent> consumer, Consumer<String> legacyConsumer) {
        throw new UnsupportedOperationException("This MessageBus does not support legacy consumption");
    }

    /**
     * Unregisters the matching handler pair registered through the temporary legacy-compatibility overload.
     * Deprecate and remove alongside that overload after migration and backlog drainage.
     */
    default void unregisterConsumer(String queue, Consumer<CloudEvent> consumer, Consumer<String> legacyConsumer) {
        throw new UnsupportedOperationException("This MessageBus does not support legacy consumption");
    }

    /**
     * Unregisters a consumer from a queue.
     *
     * @param queue the queue name
     * @param consumer the consumer to unregister
     */
    void unregisterConsumer(String queue, Consumer<CloudEvent> consumer);
}
