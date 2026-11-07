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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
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

class LegacyTaskServiceOwnershipTest {

    @Test
    void bindingStartsTheServiceOnceAndQuiescesItsRunnersBeforeRuntimeShutdown() {
        var owned = new AtomicReference<TaskServiceImpl>();
        var quiesced = new AtomicBoolean();
        TaskRunner<?> runner = mock(TaskRunner.class);
        var processor = processor();
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
            var descriptor = mock(TaskRunnerDescriptor.class);
            when(descriptor.createTaskRunner()).thenAnswer(_ -> runner);
            legacy.when(LegacyAsyncTasksRuntimeServices::getTasksRunnerContribution).thenReturn(descriptor);
            legacy.when(LegacyAsyncTasksRuntimeServices::getTaskProcessorContributions).thenReturn(List.of(processor));
            contextRunner().run(context -> {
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
                verify(runner).initTaskProcessor(any());
                legacy.verify(LegacyAsyncTasksRuntimeServices::getTasksRunnerContribution);
                legacy.verify(LegacyAsyncTasksRuntimeServices::getTaskProcessorContributions);
                context.addApplicationListener(event -> {
                    if (event instanceof ContextClosedEvent) {
                        quiesced.set(!service.isRunning());
                        verify(runner).stopRunner();
                    }
                });
            });
            assertThat(quiesced).isTrue();
            assertThat(owned.get().isRunning()).isFalse();
            verify(runner).stopRunner();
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
        TaskRunner<?> runner = mock(TaskRunner.class);
        doThrow(new IllegalStateException("runner failed")).when(runner).initTaskProcessor(any());
        var processor = processor();
        try (var legacy = mockStatic(LegacyAsyncTasksRuntimeServices.class)) {
            var descriptor = mock(TaskRunnerDescriptor.class);
            when(descriptor.createTaskRunner()).thenAnswer(_ -> runner);
            legacy.when(LegacyAsyncTasksRuntimeServices::getTasksRunnerContribution).thenReturn(descriptor);
            legacy.when(LegacyAsyncTasksRuntimeServices::getTaskProcessorContributions).thenReturn(List.of(processor));
            contextRunner().run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilityTasks", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments())).hasStackTraceContaining("runner failed");
                verify(runner).stopRunner();
            });
        }
    }

    private TaskProcessorDescriptor processor() {
        var descriptor = mock(TaskProcessorDescriptor.class);
        TaskProcessor<?> processor = mock(TaskProcessor.class);
        when(descriptor.getName()).thenReturn("probe");
        when(descriptor.getBatchSize()).thenReturn(25);
        when(descriptor.isEnabled()).thenReturn(true);
        when(descriptor.createTaskProcessor()).thenAnswer(_ -> processor);
        return descriptor;
    }

    private ApplicationContextRunner contextRunner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TaskServiceAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy");
    }
}
