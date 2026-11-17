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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.executors.DummyTask;
import com.hyland.openarch.async.tasks.message.Task;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class TaskServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(KeyValueAutoConfiguration.class, ClusterNodeAutoConfiguration.class,
                    TaskServiceAutoConfiguration.class));

    @Test
    void startsWithoutTaskProcessors() {
        var factory = new RecordingFactory(false);
        runner.withBean(TaskRunnerFactory.class, () -> factory).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(TaskService.class);
            var service = context.getBean(TaskServiceImpl.class);
            assertThat(service.isRunning()).isTrue();
            assertThat(factory.runners).isEmpty();
            assertThat(service.awaitCompletion(Duration.ZERO)).isTrue();
        });
    }

    @Test
    void startsRunnersInProcessorConfigurationOrder() {
        var factory = new RecordingFactory(false);
        runner.withBean(TaskRunnerFactory.class, () -> factory)
              .withUserConfiguration(OrderedProcessors.class)
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(factory.runners).extracting(candidate -> candidate.processor.getName())
                                             .containsExactly("early", "late");
              });
    }

    @Test
    void acceptsTasksDuringDependentBeanInitializationAndSingletonCallbacks() {
        var factory = new RecordingFactory(false);
        runner.withBean(TaskRunnerFactory.class, () -> factory)
              .withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(new PassiveProcessor()))
              .withUserConfiguration(StartupProducers.class)
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(factory.runners).hasSize(1);
                  assertThat(factory.runners.getFirst().submissions).isEqualTo(2);
                  assertThat(factory.runners.getFirst().started).isTrue();
              });
    }

    @Test
    void ownsRunnersAndUsesInjectedServices() {
        var factory = new RecordingFactory(false);
        var processor = new PassiveProcessor();
        runner.withPropertyValues("repository.clustering.id=test-node")
              .withConfiguration(AutoConfigurations.of(RepositoryManagerAutoConfiguration.class))
              .withBean(Repository.class, () -> new Repository("default", "Default", true, false, null,
                      new PoolConfiguration()))
              .withBean(TaskRunnerFactory.class, () -> factory)
              .withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(processor))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var service = context.getBean(TaskServiceImpl.class);
                  assertThat(service).isNotInstanceOf(AutoCloseable.class);
                  assertThat(service.isRunning()).isTrue();
                  assertThat(factory.runners).hasSize(1);
                  assertThat(factory.runners.getFirst().processor).isSameAs(processor);
                  var task = new DummyTask(null, 0L);
                  service.submitTask(task);
                  assertThat(task.getNodeId()).isEqualTo("test-node");
                  assertThat(service.getStatus(task.getTaskId()).getState()).isEqualTo(TaskStatus.State.SCHEDULED);
                  assertThat(service.getStatus(task.getTaskId()).isPublishedToTopic()).isTrue();
              });
        assertThat(factory.runners.getFirst().stopped).isTrue();
    }

    @Test
    void submitsToStoppedRunnersInsteadOfRejectingTheTaskName() {
        var factory = new RecordingFactory(false);
        runner.withBean(TaskRunnerFactory.class, () -> factory)
              .withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(new PassiveProcessor()))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var service = context.getBean(TaskServiceImpl.class);
                  service.stop();
                  assertThat(factory.runners.getFirst().stopped).isTrue();
                  var task = new DummyTask(null, 0L);
                  assertThat(service.isTaskAvailable(task.getTaskName())).isTrue();
                  service.submitTask(task);
                  assertThat(factory.runners.getFirst().submissions).isEqualTo(1);
              });
    }

    @Test
    void stopsTheFailedRunnerAndAlreadyStartedRunnersOnInitializationFailure() {
        var factory = new RecordingFactory(true);
        runner.withBean(TaskRunnerFactory.class, () -> factory)
              .withBean("first", TaskProcessorConfiguration.class, () ->
                      new TaskProcessorConfiguration<>("first", 100, 25, new PassiveProcessor()))
              .withBean("second", TaskProcessorConfiguration.class, () ->
                      new TaskProcessorConfiguration<>("second", 100, 25, new PassiveProcessor()))
              .run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("runner initialization failed");
                  assertThat(factory.runners).hasSize(2).allMatch(candidate -> candidate.stopped);
              });
    }

    @Test
    void stopsAllRunnersWhenStartingAConsumerFails() {
        var factory = new RecordingFactory(false);
        runner.withBean(TaskRunnerFactory.class, () -> factory)
              .withUserConfiguration(OrderedProcessors.class)
              .withBean(SmartInitializingSingleton.class, () -> () -> factory.runners.get(1).failStart = true)
              .run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("consumer startup failed");
                  assertThat(factory.runners).hasSize(2).allMatch(candidate -> candidate.stopped);
              });
    }

    @Test
    void rejectsDuplicateTaskNamesBeforeStartingRunners() {
        var factory = new RecordingFactory(false);
        runner.withBean(TaskRunnerFactory.class, () -> factory)
              .withBean("first", TaskProcessorConfiguration.class, () ->
                      new TaskProcessorConfiguration<>(new PassiveProcessor()))
              .withBean("second", TaskProcessorConfiguration.class, () ->
                      new TaskProcessorConfiguration<>(new PassiveProcessor()))
              .run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate async task");
                  assertThat(factory.runners).isEmpty();
              });
    }

    @Test
    void retainsRepositoryValidationWhenAManagerIsPresent() {
        runner.withBean(TaskRunnerFactory.class, () -> new RecordingFactory(false))
              .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class))
              .withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(new PassiveProcessor()))
              .run(context -> assertThatThrownBy(() ->
                      context.getBean(TaskService.class).submitTask(new DummyTask(null, 0L)))
                      .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown repository: default"));
    }

    @Test
    void reportsMemoryWorkerErrorsThroughTheInjectedService() {
        var allowProcessing = new CountDownLatch(1);
        var processor = new PassiveProcessor() {
            @Override
            public void process(DummyTask task) {
                try {
                    if (!allowProcessing.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test did not release worker");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                throw new IllegalStateException("integration processor failed");
            }
        };
        runner.withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(processor))
              .run(context -> {
                  try {
                      var service = context.getBean(TaskService.class);
                      var task = new DummyTask(null, 0L);
                      service.submitTask(task);
                      allowProcessing.countDown();
                      assertThat(service.awaitCompletion(Duration.ofSeconds(5))).isTrue();
                      TaskStatus status = service.getStatus(task.getTaskId());
                      assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
                      assertThat(status.getErrorMessage()).isEqualTo("integration processor failed");
                      assertThat(status.getErrorCode()).isEqualTo(500);
                  } finally {
                      allowProcessing.countDown();
                  }
              });
    }

    @Test
    void doesNotManageAnApplicationProvidedTaskService() {
        var supplied = mock(TaskService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(TaskServiceAutoConfiguration.class))
                                     .withBean(TaskService.class, () -> supplied).run(context -> {
                                         assertThat(context).hasSingleBean(TaskService.class);
                                         assertThat(context.getBean(TaskService.class)).isSameAs(supplied);
                                         assertThat(context).doesNotHaveBean("taskServiceLifecycle");
                                         assertThat(context).doesNotHaveBean(TaskRunnerFactory.class);
                                     });
    }

    @Test
    void validatesSizesAndRetainsModuleDefaults() {
        var defaults = new TaskProcessorConfiguration<>(new PassiveProcessor());
        assertThat(defaults.bucketSize()).isEqualTo(100);
        assertThat(defaults.batchSize()).isEqualTo(25);
        assertThatThrownBy(() -> new TaskProcessorConfiguration<>("dummyTask", 100, 0, new PassiveProcessor()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Configuration(proxyBeanMethods = false)
    static class StartupProducers {
        @Bean
        DummyTask initializationTask(TaskServiceImpl tasks) {
            assertThat(tasks.isRunning()).isFalse();
            assertThat(((RecordingRunner<?>) tasks.getRunner("dummyTask")).started).isFalse();
            var task = new DummyTask(null, 0L);
            tasks.submitTask(task);
            return task;
        }

        @Bean
        SmartInitializingSingleton singletonTaskProducer(TaskServiceImpl tasks) {
            return () -> {
                assertThat(tasks.isRunning()).isFalse();
                assertThat(((RecordingRunner<?>) tasks.getRunner("dummyTask")).started).isFalse();
                tasks.submitTask(new DummyTask(null, 0L));
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OrderedProcessors {

        @Bean
        @Order(20)
        TaskProcessorConfiguration<?> lateProcessor() {
            return namedProcessor("late");
        }

        @Bean
        @Order(10)
        TaskProcessorConfiguration<?> earlyProcessor() {
            return namedProcessor("early");
        }

        private TaskProcessorConfiguration<?> namedProcessor(String name) {
            return new TaskProcessorConfiguration<>(new PassiveProcessor() {
                @Override
                public String getName() {
                    return name;
                }
            });
        }
    }

    static class PassiveProcessor implements TaskProcessor<DummyTask> {
        @Override
        public String getName() {
            return "dummyTask";
        }

        @Override
        public Class<DummyTask> getTaskClass() {
            return DummyTask.class;
        }

        @Override
        public void process(DummyTask task) {
        }
    }

    static class RecordingFactory implements TaskRunnerFactory {
        final List<RecordingRunner<?>> runners = new ArrayList<>();
        final boolean failSecondRunner;

        RecordingFactory(boolean failSecondRunner) {
            this.failSecondRunner = failSecondRunner;
        }

        @Override
        public <T extends Task> TaskRunner<T> createRunner(TaskService service) {
            var created = new RecordingRunner<T>(service, failSecondRunner && runners.size() == 1);
            runners.add(created);
            return created;
        }
    }

    static class RecordingRunner<T extends Task> implements TaskRunner<T> {
        final TaskService service;
        final boolean fail;
        TaskProcessor<T> processor;
        volatile boolean stopped;
        boolean started;
        boolean failStart;
        int submissions;

        RecordingRunner(TaskService service, boolean fail) {
            this.service = service;
            this.fail = fail;
        }

        @Override
        public void initTaskProcessor(TaskProcessor<T> processor) {
            this.processor = processor;
            if (fail) {
                throw new IllegalStateException("runner initialization failed");
            }
        }

        @Override
        public void startRunner() {
            started = true;
            if (failStart) {
                throw new IllegalStateException("consumer startup failed");
            }
        }

        @Override
        public void submitTask(String key, String message, boolean throwOnError) {
            submissions++;
        }

        @Override
        public void stopRunner() {
            assertThat(service.getStatus("shutdown-probe").getState()).isEqualTo(TaskStatus.State.UNKNOWN);
            stopped = true;
        }
    }
}
