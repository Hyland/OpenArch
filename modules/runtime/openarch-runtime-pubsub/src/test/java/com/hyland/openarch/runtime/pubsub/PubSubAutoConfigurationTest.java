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

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;

class PubSubAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
            .withConfiguration(AutoConfigurations.of(PubSubAutoConfiguration.class));

    @Test
    void discoversTheServiceAndDefersLegacyInitialization() throws Exception {
        var imports = Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"));
        assertThat(imports).contains(PubSubAutoConfiguration.class.getName());

        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(PubSubService.class);
            assertThat(context.getSourceApplicationContext().getBeanFactory().containsSingleton("legacyPubSubService"))
                    .isFalse();
        });
    }

    @Test
    void ownsTheProviderExactlyOnceAndRejectsUseAfterClose() {
        var provider = new RecordingProvider();
        runner.withBean(PubSubProviderFactory.class, () -> () -> provider).run(context -> {
            assertThat(context).hasSingleBean(PubSubService.class);
            var service = context.getBean(PubSubServiceImpl.class);
            assertThat(provider.initializeCount).isEqualTo(1);
            service.close();
            service.close();
            assertThat(provider.closeCount).isEqualTo(1);
            assertThatThrownBy(() -> service.publish("topic", "message")).isInstanceOf(IllegalStateException.class);
        });
        assertThat(provider.closeCount).isEqualTo(1);
    }

    @Test
    void legacyConsumerGetsAStartedServiceAndRunnerDoesNotStartItAgain() {
        var provider = new RecordingProvider();
        runner.withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(PubSubProviderFactory.class, () -> () -> provider).run(context -> {
                    assertThat(context.getSourceApplicationContext().getBeanFactory()
                            .containsSingleton("legacyPubSubService")).isFalse();
                    assertThat(context.getBean(LegacyServiceBinding.class).resolve())
                            .isSameAs(context.getBean(PubSubService.class));
                    assertThat(provider.initializeCount).isEqualTo(1);
                    context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                    assertThat(provider.initializeCount).isEqualTo(1);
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

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void brokerKeepsItsReceivingOwnerAndUnregistersTheSameCallback(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode).run(context -> {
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
            runner.withPropertyValues("openarch.runtime.mode=" + mode).run(second ->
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
        try (var service = new PubSubServiceImpl()) {
            var received = new ArrayList<String>();
            service.registerSubscriber("topic", (topic, message) -> received.add(message));
            service.start();
            service.publish("topic", "first");
            service.stop();
            service.start();
            service.publish("topic", "second");
            assertThat(received).containsExactly("first", "second");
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
