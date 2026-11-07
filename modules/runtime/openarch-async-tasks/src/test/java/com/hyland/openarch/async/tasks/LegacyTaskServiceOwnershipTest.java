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
package com.hyland.openarch.async.tasks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.event.ContextClosedEvent;

import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;

class LegacyTaskServiceOwnershipTest {

    @Test
    void bindingStartsTheServiceOnceAndQuiescesItsRunnersBeforeRuntimeShutdown() {
        var owned = new AtomicReference<TaskServiceImpl>();
        var quiesced = new AtomicBoolean();
        var factory = new TaskServiceAutoConfigurationTest.RecordingFactory(false);
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
            contextRunner().withBean(TaskRunnerFactory.class, () -> factory)
                    .withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(
                            "probe", 101, 17, new TaskServiceAutoConfigurationTest.PassiveProcessor())).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBeanFactory().containsSingleton("legacyTaskService")).isFalse();
                legacy.verifyNoInteractions();
                var binding = context.getBean(LegacyServiceBinding.class);
                var service = (TaskServiceImpl) binding.resolve();
                owned.set(service);
                assertThat(service.isRunning()).isTrue();
                assertThat(service.isTaskAvailable("probe")).isTrue();
                assertThat(binding.resolve()).isSameAs(service);
                context.getBean("initializeCompatibilityTasks", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments());
                assertThat(factory.runners).hasSize(1);
                assertThat(context.getBean(TaskProcessorConfiguration.class).batchSize()).isEqualTo(17);
                legacy.verifyNoInteractions();
                context.addApplicationListener(event -> {
                    if (event instanceof ContextClosedEvent) {
                        quiesced.set(!service.isRunning());
                        assertThat(factory.runners.getFirst().stopped).isTrue();
                    }
                });
            });
            assertThat(quiesced).isTrue();
            assertThat(owned.get().isRunning()).isFalse();
            assertThat(factory.runners.getFirst().stopped).isTrue();
        }
    }

    @Test
    void replacementServiceIsBoundWithoutInitializingCompatibilityRegistries() {
        var service = mock(TaskService.class);
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
            contextRunner().withBean(TaskService.class, () -> service).run(context -> {
                assertThat(context).hasNotFailed().doesNotHaveBean("legacyTaskService")
                        .doesNotHaveBean("initializeCompatibilityTasks");
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
            });
            legacy.verifyNoInteractions();
        }
        verifyNoInteractions(service);
    }

    @Test
    void failedRunnerInitializationClosesTheRunnerAndFailsCompatibilityStartup() {
        var factory = new TaskServiceAutoConfigurationTest.RecordingFactory(true);
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
            contextRunner().withBean(TaskRunnerFactory.class, () -> factory)
                    .withBean("first", TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(
                            "first", 100, 25, new TaskServiceAutoConfigurationTest.PassiveProcessor()))
                    .withBean("second", TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(
                            "second", 100, 25, new TaskServiceAutoConfigurationTest.PassiveProcessor())).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilityTasks", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments())).hasStackTraceContaining("runner initialization failed");
                assertThat(factory.runners).hasSize(2).allMatch(runner -> runner.stopped);
            });
            legacy.verifyNoInteractions();
        }
    }

    private ApplicationContextRunner contextRunner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TaskServiceAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(KeyValueService.class, () -> {
                    var keys = mock(KeyValueService.class);
                    var store = mock(KeyValueStore.class);
                    when(keys.getKeyValueStore(anyString())).thenReturn(store);
                    return keys;
                });
    }
}
