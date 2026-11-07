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
package com.hyland.openarch.ecm.core.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.transaction.Status;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskRunner;
import com.hyland.openarch.async.tasks.TaskRunnerFactory;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.message.Task;
import com.hyland.openarch.ecm.core.api.ConcurrentUpdateException;
import com.hyland.openarch.ecm.core.event.config.EventExecutionProperties;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventContextImpl;
import com.hyland.openarch.ecm.core.event.impl.EventImpl;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.event.impl.EventListenerList;
import com.hyland.openarch.ecm.core.event.impl.PostCommitEventExecutor;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class EventServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(EventServiceAutoConfiguration.class));

    @Test
    void cachedContextPauseAndRestartKeepTheEventServiceUsable() {
        var observed = new ArrayList<String>();
        var owner = new AtomicReference<EventServiceImpl>();
        runner.withBean(EventListenerDescriptor.class, () ->
                new EventListenerDescriptor("owned", 0, null, event -> observed.add(event.getName())))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var service = context.getBean(EventServiceImpl.class);
                  owner.set(service);
                  for (int attempt = 0; attempt < 2; attempt++) {
                      context.getSourceApplicationContext().pause();
                      assertThat(service.isRunning()).isFalse();
                      context.getSourceApplicationContext().restart();
                      assertThat(context.getBean(EventServiceImpl.class)).isSameAs(service);
                      service.fireEvent(inlineEvent("restarted-" + attempt));
                  }
                  assertThat(observed).containsExactly("restarted-0", "restarted-1");
                  service.addEventListener(new EventListenerDescriptor("added", 1, Set.of("explicit-restart"),
                          event -> observed.add("added")));
                  context.getSourceApplicationContext().stop();
                  assertThat(service.isRunning()).isFalse();
                  context.getSourceApplicationContext().start();
                  assertThat(service.isRunning()).isTrue();
                  service.fireEvent(inlineEvent("explicit-restart"));
                  assertThat(observed).containsExactly("restarted-0", "restarted-1", "explicit-restart", "added");
              });
        assertThat(owner.get().isRunning()).isFalse();
        assertThatThrownBy(owner.get()::start).isInstanceOf(IllegalStateException.class)
                                            .hasMessage("Event service is closed");
    }

    @Test
    void moduleDiscoversNativeEventsWithoutCompetingWithLegacyXml() throws Exception {
        assertThat(Files.readAllLines(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .contains(EventServiceAutoConfiguration.class.getName());
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.containsBean("legacyEventService")).isTrue();
            assertThat(context.getBeanFactory().containsSingleton("legacyEventService")).isFalse();
        });
    }

    @Test
    void nativeEventServiceBootsWithoutTheRuntimeApiPackage() {
        runner.withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(EventService.class);
                    var service = context.getBean(EventServiceImpl.class);
                    service.fireEvent(inlineEvent("runtime-api-free"));
                    assertThat(service.isRunning()).isTrue();
                });
    }

    @Test
    void invokesInjectedListenersInPriorityOrderAndAppliesFilters() {
        var observed = new ArrayList<String>();
        runner.withBean("later", EventListenerDescriptor.class, () ->
                      new EventListenerDescriptor("later", 20, Set.of("accepted"), event -> observed.add("later")))
              .withBean("earlier", EventListenerDescriptor.class, () ->
                      new EventListenerDescriptor("earlier", 10, Set.of("accepted"), event -> observed.add("earlier")))
              .run(context -> {
                  var service = context.getBean(EventServiceImpl.class);
                  service.fireEvent(inlineEvent("ignored"));
                  assertThat(observed).isEmpty();
                  service.fireEvent(inlineEvent("accepted"));
                  assertThat(observed).containsExactly("earlier", "later");
                  assertThat(service.isRunning()).isTrue();
                  assertThat(Framework.isInitialized()).isFalse();
              });
    }

    @Test
    void retainsConcurrentUpdatePropagation() {
        runner.withBean(EventListenerDescriptor.class, () ->
                new EventListenerDescriptor("failing", 0, null, event -> {
                    throw new ConcurrentUpdateException("retry");
                })).run(context -> assertThatThrownBy(() ->
                        context.getBean(EventService.class).fireEvent(inlineEvent("event")))
                        .isInstanceOf(ConcurrentUpdateException.class).hasMessage("retry"));
    }

    @Test
    void bindsExistingPropertyNamesAndDefaults() {
        runner.run(context -> {
            var policy = context.getBean(EventExecutionProperties.class);
            assertThat(policy.shutdown().timeoutMillis()).isEqualTo(5000);
            assertThat(policy.tx().postCommitExecutor().timeoutMs()).isEqualTo(300);
            assertThat(policy.tx().bulkExecutor().timeout()).isEqualTo(600);
        });
        runner.withPropertyValues("com.hyland.openarch.ecm.core.event.shutdown.timeoutMillis=42",
                "com.hyland.openarch.ecm.core.event.tx.PostCommitExecutor.timeoutMs=43",
                "com.hyland.openarch.ecm.core.event.tx.BulkExecutor.timeout=44").run(context -> {
                    var policy = context.getBean(EventExecutionProperties.class);
                    assertThat(policy.shutdown().timeoutMillis()).isEqualTo(42);
                    assertThat(policy.tx().postCommitExecutor().timeoutMs()).isEqualTo(43);
                    assertThat(policy.tx().bulkExecutor().timeout()).isEqualTo(44);
                });
    }

    @Test
    void rejectsNegativeTimeouts() {
        runner.withPropertyValues("com.hyland.openarch.ecm.core.event.shutdown.timeoutMillis=-1").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("Event execution timeouts must not be negative");
        });
    }

    @Test
    void leavesAnApplicationServiceAndItsLifecycleAlone() {
        var supplied = mock(EventService.class);
        runner.withBean(EventService.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(EventService.class);
            assertThat(context.getBean(EventService.class)).isSameAs(supplied);
            assertThat(context).doesNotHaveBean("eventServiceLifecycle");
        });
    }

    @Test
    void stopsTasksBeforeEventsAndDestroysListenerBeansLast() {
        var service = new AtomicReference<EventServiceImpl>();
        var sawShutdown = new AtomicBoolean();
        var taskStoppedBeforeEvents = new AtomicBoolean();
        class CloseAwareListener implements EventListener, AutoCloseable {
            @Override
            public void handleEvent(Event event) {
            }

            @Override
            public void close() {
                sawShutdown.set(!service.get().isRunning());
            }
        }
        var listener = new CloseAwareListener();
        var factory = new TaskRunnerFactory() {
            @Override
            public <T extends Task> TaskRunner<T> createRunner(TaskService tasks) {
                return new TaskRunner<>() {
                    @Override
                    public void initTaskProcessor(TaskProcessor<T> processor) {
                    }

                    @Override
                    public void submitTask(String key, String message, boolean throwOnError) {
                    }

                    @Override
                    public void stopRunner() {
                        taskStoppedBeforeEvents.set(service.get().isRunning());
                    }
                };
            }
        };
        var processor = new TaskProcessor<Task>() {
            @Override
            public String getName() {
                return "lifecycle";
            }

            @Override
            public Class<Task> getTaskClass() {
                return Task.class;
            }

            @Override
            public void process(Task task) {
            }
        };
        runner.withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class, TaskServiceAutoConfiguration.class))
              .withBean(TaskRunnerFactory.class, () -> factory)
              .withBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(processor))
              .withBean(CloseAwareListener.class, () -> listener)
              .withBean(EventListenerDescriptor.class, () -> new EventListenerDescriptor("owned", 0, null, listener))
              .run(context -> service.set(context.getBean(EventServiceImpl.class)));
        assertThat(taskStoppedBeforeEvents).isTrue();
        assertThat(sawShutdown).isTrue();
    }

    @Test
    void registersOneSynchronizationAndDiscardsRolledBackEvents() throws Exception {
        var transaction = mock(Transaction.class);
        var manager = mock(TransactionManager.class);
        when(manager.getTransaction()).thenReturn(transaction);
        var executor = mock(PostCommitEventExecutor.class);
        try (var transactions = mockStatic(TransactionHelper.class);
                var service = nativeService(executor)) {
            transactions.when(TransactionHelper::isTransactionActive).thenReturn(true);
            transactions.when(TransactionHelper::lookupTransactionManager).thenReturn(manager);
            service.start();
            service.fireEvent(new EventImpl("first", new EventContextImpl()));
            service.fireEvent(new EventImpl("second", new EventContextImpl()));
            verify(transaction, times(1)).registerSynchronization(service);
            verify(executor, never()).run(anyList(), any());
            service.afterCompletion(Status.STATUS_ROLLEDBACK);
            service.afterCompletion(Status.STATUS_COMMITTED);
            verify(executor, never()).run(anyList(), any());
            service.close();
        }
        verify(executor, times(1)).shutdown(5000);
    }

    @Test
    void contextsDoNotShareThreadLocalEventBuffers() {
        var firstExecutor = mock(PostCommitEventExecutor.class);
        var secondExecutor = mock(PostCommitEventExecutor.class);
        try (var transactions = mockStatic(TransactionHelper.class);
                var first = nativeService(firstExecutor);
                var second = nativeService(secondExecutor)) {
            first.start();
            second.start();
            first.fireEvent(new EventImpl("first", new EventContextImpl()));
            second.fireEvent(new EventImpl("second", new EventContextImpl()));
            first.afterCompletion(Status.STATUS_COMMITTED);
            second.afterCompletion(Status.STATUS_COMMITTED);
            verify(firstExecutor).run(anyList(), argThat(bundle ->
                    bundle.size() == 1 && bundle.iterator().next().getName().equals("first")));
            verify(secondExecutor).run(anyList(), argThat(bundle ->
                    bundle.size() == 1 && bundle.iterator().next().getName().equals("second")));
        }
    }

    private static EventImpl inlineEvent(String name) {
        var event = new EventImpl(name, new EventContextImpl());
        event.setInline(true);
        return event;
    }

    private static EventServiceImpl nativeService(PostCommitEventExecutor executor) {
        var descriptor = new EventListenerDescriptor("post", 0, null, (PostCommitEventListener) bundle -> { },
                null, null, false);
        return new EventServiceImpl(new EventListenerList(List.of(descriptor)), executor, 5000);
    }
}
