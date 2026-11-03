/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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

import java.util.concurrent.atomic.AtomicReference;

import com.hyland.openarch.common.utils.BatchUtils;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.hyland.openarch.common.utils.TooLargeException;
import com.hyland.openarch.ecm.core.api.RepositoryException;

import com.hyland.openarch.async.tasks.message.AbstractTask;
import com.hyland.openarch.async.tasks.message.Task;

/**
 * Regression test for the fix restoring propagation of {@link TooLargeException} out of
 * {@link TaskServiceImpl#submitTask}.
 * <p>
 * {@link BatchUtils#tryWithSplit} relies on catching {@link TooLargeException} <em>by
 * type</em> to split an oversized batch and retry. A defensive {@code catch (Exception e)} block that rewraps
 * every failure into a {@link RepositoryException} (added for HXCS-8351) silently defeated that mechanism, letting
 * SNS "message too large" failures escape all the way up instead of being retried with a smaller batch
 * (HXCS-8685).
 * <p>
 * A context-owned {@link ThrowingTaskRunner} is supplied by the normal runner factory, without reflection or
 * shared failure state.
 */
class TaskServiceImplTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(
            NativeTaskTestConfiguration.class, NativeTaskTestConfiguration.DummyTasks.class, FailingRunner.class);

    private static final class TestTask extends AbstractTask {

        TestTask() {
            // null taskId lets AbstractTask generate one in the "<taskName>:<uuid>" format used in production;
            // a bare UUID would instead hit TaskServiceImpl#getStatus's legacy-format lookup branch and never
            // match the plain key written by #setStatus.
            super(null, DummyBatchTaskProcessor.DUMMY_TASK_NAME, null, "Administrator", "node1", null);
        }
    }

    @Test
    void shouldPropagateTooLargeExceptionUnwrappedSoThatItCanBeSplitAndRetried() {
        runner.run(context -> {
            context.getBean(FailingRunner.class).failure.set(new TooLargeException("message too large"));
            var service = context.getBean(TaskService.class);
            var task = new TestTask();
            assertThatThrownBy(() -> service.submitTask(task, true))
                    .isInstanceOf(TooLargeException.class).hasMessage("message too large");
            var status = service.getStatus(task.getTaskId());
            assertThat(status.getState()).isEqualTo(TaskStatus.State.ABORTED);
            assertThat(status.getErrorMessage()).isEqualTo("message too large");
        });
    }

    @Test
    void shouldStillWrapUnrelatedExceptionsInRepositoryException() {
        runner.run(context -> {
            context.getBean(FailingRunner.class).failure.set(new IllegalStateException("broker unavailable"));
            var service = context.getBean(TaskService.class);
            var task = new TestTask();
            assertThatThrownBy(() -> service.submitTask(task, true))
                    .isInstanceOf(RepositoryException.class).hasCauseInstanceOf(IllegalStateException.class);
            var status = service.getStatus(task.getTaskId());
            assertThat(status.getState()).isEqualTo(TaskStatus.State.ABORTED);
            assertThat(status.getErrorMessage()).isEqualTo("broker unavailable");
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class FailingRunner {
        final AtomicReference<RuntimeException> failure = new AtomicReference<>();

        @Bean
        TaskRunnerFactory runnerFactory() {
            return new TaskRunnerFactory() {
                @Override
                public <T extends Task> TaskRunner<T> createRunner(TaskService service) {
                    return new ThrowingTaskRunner<>(failure::get);
                }
            };
        }
    }
}
