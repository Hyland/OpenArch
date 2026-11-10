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
package com.hyland.openarch.runtime.pubsub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

class PubSubAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PubSubAutoConfiguration.class));

    @Test
    void ownsTheProviderExactlyOnceAndRejectsUseAfterClose() {
        var provider = new RecordingProvider();
        runner.withBean(PubSubProviderFactory.class, () -> () -> provider).run(context -> {
            assertThat(context).hasSingleBean(PubSubService.class);
            var service = context.getBean(PubSubServiceImpl.class);
            assertThat(service).isNotInstanceOf(AutoCloseable.class);
            assertThat(provider.initializeCount).isEqualTo(1);
            service.close();
            service.close();
            assertThat(provider.closeCount).isEqualTo(1);
            assertThatThrownBy(() -> service.publish("topic", "message")).isInstanceOf(IllegalStateException.class);
        });
        assertThat(provider.closeCount).isEqualTo(1);
    }

    @Test
    void destroysTheProviderWithTheContext() {
        var provider = new RecordingProvider();
        runner.withBean(PubSubProviderFactory.class, () -> () -> provider).run(context -> {
            assertThat(provider.initializeCount).isEqualTo(1);
            assertThat(provider.closeCount).isZero();
        });
        assertThat(provider.closeCount).isEqualTo(1);
    }

    @Test
    void closesProvidersWhoseInitializationFails() {
        var provider = new RecordingProvider();
        provider.initializeFailure = new IllegalArgumentException("initialization failed");
        runner.withBean(PubSubProviderFactory.class, () -> () -> provider).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCause(provider.initializeFailure);
        });
        assertThat(provider.closeCount).isEqualTo(1);
    }

    @Test
    void initializationErrorClosesTheCandidateAndSuppressesCleanupFailure() {
        var provider = mock(PubSubProvider.class);
        var failure = new AssertionError("initialization failed");
        var cleanupFailure = new IllegalStateException("close failed");
        doThrow(failure).when(provider).initialize(any());
        doThrow(cleanupFailure).when(provider).close();
        var service = new PubSubServiceImpl(() -> provider);
        try {
            assertThatThrownBy(service::start).isSameAs(failure).hasSuppressedException(cleanupFailure);
            assertThat(service.getProvider()).isNull();
        } finally {
            service.close();
        }
        verify(provider).close();
    }

    @Test
    void keepsSubscriptionsIsolatedBetweenContexts() {
        var received = new ArrayList<String>();
        runner.run(first -> {
            first.getBean(PubSubService.class).registerSubscriber("topic", (topic, message) -> received.add(message));
            runner.run(second -> second.getBean(PubSubService.class).publish("topic", "not-shared"));
            assertThat(received).isEmpty();
            first.getBean(PubSubService.class).publish("topic", "local");
            assertThat(received).containsExactly("local");
        });
    }

    @Test
    void brokerKeepsItsReceivingOwnerAndUnregistersTheSameCallback() {
        runner.run(context -> {
            var received = new ArrayList<String>();
            PubSubService service = context.getBean(PubSubService.class);
            var broker = new AbstractPubSubBroker<Message>(service) {
                @Override
                public Message deserialize(String message) {
                    return new Message(message);
                }

                @Override
                public void receivedMessage(Message message) {
                    received.add(message.value());
                }
            };
            broker.initialize("topic", "local");
            runner.run(second ->
                    second.getBean(PubSubService.class).publish("topic", "other:not-shared"));
            assertThat(received).isEmpty();
            service.publish("topic", "other:first");
            broker.close();
            service.publish("topic", "other:ignored");
            assertThat(received).containsExactly("first");
        });
    }

    @Test
    void preservesSubscribersAcrossAnExplicitStopAndRestart() {
        var service = new PubSubServiceImpl();
        try {
            var received = new ArrayList<String>();
            service.registerSubscriber("topic", (topic, message) -> received.add(message));
            service.start();
            service.publish("topic", "first");
            service.stop();
            service.start();
            service.publish("topic", "second");
            assertThat(received).containsExactly("first", "second");
        } finally {
            service.close();
        }
    }

    private record Message(String value) implements SerializableMessage {

        @Override
        public void serialize(Writer writer) throws IOException {
            writer.write(value);
        }
    }

    private static class RecordingProvider extends MemPubSubProvider {

        int initializeCount;

        int closeCount;

        RuntimeException initializeFailure;

        @Override
        public void initialize(Map<String, List<BiConsumer<String, String>>> subscribers) {
            initializeCount++;
            if (initializeFailure != null) {
                throw initializeFailure;
            }
            super.initialize(subscribers);
        }

        @Override
        public void close() {
            closeCount++;
            super.close();
        }
    }
}
