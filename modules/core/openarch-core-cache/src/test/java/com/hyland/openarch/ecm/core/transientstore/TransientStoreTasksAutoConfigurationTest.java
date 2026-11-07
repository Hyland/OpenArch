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
package com.hyland.openarch.ecm.core.transientstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.scheduler.ScheduleDefinition;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreTasksAutoConfiguration;
class TransientStoreTasksAutoConfigurationTest {

    @Test
    void contributesTheExistingGcTaskAndScheduleWithoutRuntimeLookup() {
        var tasks = mock(TaskService.class);
        var stores = mock(TransientStoreService.class);
        runner(tasks, stores).run(context -> {
                assertThat(context).hasNotFailed();
                var task = context.getBean("transientStorageGCTask", TaskProcessorConfiguration.class);
                assertThat(task.name()).isEqualTo("transientStorageGC");
                var schedule = context.getBean("transientStoreGC", ScheduleDefinition.class);
                assertThat(schedule.id()).isEqualTo("transientStoreGC");
                assertThat(schedule.cronExpression()).isEqualTo("0 0/20 * * * ?");
                schedule.jobs().get().run();
                verify(tasks).submitTask(argThat(message -> "transientStorageGC".equals(message.getTaskName())
                        && message.getRepository() == null && message.getUsername() == null));
        });
        runner(tasks, stores).withPropertyValues("nuxeo.transientstore.gc.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean("transientStoreGC");
                    assertThat(context).hasBean("transientStorageGCTask");
                });
    }

    @Test
    void compatibilityScheduleIsTypedWithoutRequiringNativeTaskServices() {
        var compatibility = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TransientStoreTasksAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy");
        compatibility.run(context -> {
            assertThat(context).hasNotFailed();
            var task = context.getBean("transientStorageGCTask", TaskProcessorConfiguration.class);
            assertThat(task.name()).isEqualTo("transientStorageGC");
            assertThat(task.processor()).isInstanceOf(TransientStorageGCTaskProcessor.class);
            var definition = context.getBean("transientStoreGC", ScheduleDefinition.class);
            assertThat(definition.cronExpression()).isEqualTo("0 0/20 * * * ?");
            assertThat(definition.jobs().get()).isInstanceOf(TransientStorageGCScheduledJob.class);
            assertThat(definition.jobs().get()).isNotSameAs(definition.jobs().get());
        });
        compatibility.withPropertyValues("nuxeo.transientstore.gc.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean("transientStoreGC"));
        var replacement = new ScheduleDefinition("transientStoreGC", "0 0 0 1 1 ? 2099", () -> () -> { });
        compatibility.withBean("transientStoreGC", ScheduleDefinition.class, () -> replacement)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("transientStoreGC", ScheduleDefinition.class)).isSameAs(replacement);
                });
    }

    @Test
    void compatibilityGcUsesDeferredSpringOwnersForSchedulingAndProcessing() {
        var tasks = mock(TaskService.class);
        var stores = mock(TransientStoreService.class);
        var status = new TaskStatus("task");
        var message = mock(RepositoryTask.class);
        when(message.getTaskId()).thenReturn("task");
        when(tasks.getStatus("task")).thenReturn(status);
        runner(tasks, stores).withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed();
            var definition = context.getBean("transientStoreGC", ScheduleDefinition.class);
            definition.jobs().get().run();
            verify(tasks).submitTask(argThat(task -> "transientStorageGC".equals(task.getTaskName())
                    && task.getRepository() == null && task.getUsername() == null));
            var processor = context.getBean("transientStorageGCTask", TaskProcessorConfiguration.class).processor();
            ((TransientStorageGCTaskProcessor) processor).process(message);
            verify(stores).doGC();
            verify(tasks).setStatus(status);
            assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        });
    }

    @Test
    void gcProcessorPreservesCompletionAndFailureStatusThroughInjectedServices() {
        for (boolean failure : new boolean[] { false, true }) {
            var tasks = mock(TaskService.class);
            var stores = mock(TransientStoreService.class);
            var status = new TaskStatus("task");
            var task = mock(RepositoryTask.class);
            when(task.getTaskId()).thenReturn("task");
            when(tasks.getStatus("task")).thenReturn(status);
            var error = new IllegalStateException("gc failed");
            if (failure) {
                doThrow(error).when(stores).doGC();
            }
            var processor = new TransientStorageGCTaskProcessor(() -> tasks, stores);
            if (failure) {
                assertThatThrownBy(() -> processor.process(task)).isSameAs(error);
                assertThat(status.getErrorMessage()).isEqualTo("gc failed");
            } else {
                processor.process(task);
                assertThat(status.getErrorMessage()).isNull();
            }
            assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
            verify(stores).doGC();
            verify(tasks).setStatus(status);
        }
    }

    private ApplicationContextRunner runner(TaskService tasks, TransientStoreService stores) {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(TransientStoreTasksAutoConfiguration.class))
                .withBean(TaskService.class, () -> tasks)
                .withBean(TransientStoreService.class, () -> stores);
    }
}
