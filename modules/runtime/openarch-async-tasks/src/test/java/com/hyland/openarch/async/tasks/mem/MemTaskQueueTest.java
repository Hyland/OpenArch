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
package com.hyland.openarch.async.tasks.mem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskServiceImpl;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.AbstractTask;
import com.hyland.openarch.runtime.api.Framework;

class MemTaskQueueTest {

    /** Test task whose retry count can be set at construction. */
    public static class RetryTask extends AbstractTask {

        public RetryTask() {
            // Empty constructor for deserialization
        }

        RetryTask(int retries) {
            super("retryId", "retryTask", "default", "Administrator", null, 1L);
            this.retryCount = retries;
        }
    }

    /** Processor that records tasks, optionally fails, and stops the queue once the given number of calls is done. */
    private static class RecordingProcessor implements TaskProcessor<RetryTask> {

        final List<RetryTask> processed = new ArrayList<>();

        final int failures;

        final int stopAfterCalls;

        final AtomicReference<MemTaskQueue<RetryTask>> queue = new AtomicReference<>();

        int calls;

        RecordingProcessor(int failures, int stopAfterCalls) {
            this.failures = failures;
            this.stopAfterCalls = stopAfterCalls;
        }

        @Override
        public String getName() {
            return "recording";
        }

        @Override
        public Class<RetryTask> getTaskClass() {
            return RetryTask.class;
        }

        @Override
        public void process(RetryTask task) {
            calls++;
            processed.add(task);
            if (calls >= stopAfterCalls) {
                queue.get().stop();
            }
            if (calls <= failures) {
                throw new IllegalStateException("failure " + calls);
            }
        }
    }

    private static MemTaskQueue<RetryTask> queueFor(RecordingProcessor processor) {
        var queue = new MemTaskQueue<>(processor);
        processor.queue.set(queue);
        return queue;
    }

    private static String taskJson(int retries) {
        return TaskServiceImpl.MAPPER.writeValueAsString(new RetryTask(retries));
    }

    private static String cloudEvent(String contentType, String data) {
        var type = contentType == null ? "" : ",\"datacontenttype\":\"" + contentType + "\"";
        return "{\"specversion\":\"1.0\",\"id\":\"1\",\"source\":\"test\",\"type\":\"t\"" + type + ",\"data\":" + data
                + "}";
    }

    @Test
    void processesLegacyMessage() {
        var processor = new RecordingProcessor(0, 1);
        var queue = queueFor(processor);
        queue.publishMessageToQueue("k", taskJson(0));

        queue.run();

        assertThat(processor.processed).hasSize(1);
        assertThat(processor.processed.getFirst().getTaskId()).isEqualTo("retryId");
    }

    @Test
    void unwrapsJsonCloudEventData() {
        var processor = new RecordingProcessor(0, 1);
        var queue = queueFor(processor);
        queue.publishMessageToQueue("k", cloudEvent("application/json; charset=utf-8", taskJson(0)));

        queue.run();

        assertThat(processor.processed).hasSize(1);
        assertThat(processor.processed.getFirst().getTaskName()).isEqualTo("retryTask");
    }

    @Test
    void unwrapsStringCloudEventData() {
        var processor = new RecordingProcessor(0, 1);
        var queue = queueFor(processor);
        var data = TaskServiceImpl.MAPPER.writeValueAsString(taskJson(0));
        queue.publishMessageToQueue("k", cloudEvent(null, data));

        queue.run();

        assertThat(processor.processed).hasSize(1);
    }

    @Test
    void unwrapsStructuredJsonSuffixContentType() {
        var processor = new RecordingProcessor(0, 1);
        var queue = queueFor(processor);
        queue.publishMessageToQueue("k", cloudEvent("application/cloudevents+json", taskJson(0)));

        queue.run();

        assertThat(processor.processed).hasSize(1);
    }

    @Test
    void retriesUntilSuccess() {
        var processor = new RecordingProcessor(2, 3);
        var queue = queueFor(processor);
        queue.publishMessageToQueue("k", taskJson(2));

        queue.run();

        assertThat(processor.calls).isEqualTo(3);
    }

    @Test
    void marksStatusCompletedWithErrorWhenRetriesExhausted() {
        var processor = new RecordingProcessor(10, 2);
        var queue = queueFor(processor);
        queue.publishMessageToQueue("k", taskJson(1));
        var taskService = mock(TaskService.class);
        var status = new TaskStatus("retryId");
        when(taskService.getStatus("retryId")).thenReturn(status);

        try (MockedStatic<Framework> framework = mockStatic(Framework.class)) {
            framework.when(() -> Framework.getService(TaskService.class)).thenReturn(taskService);
            queue.run();
        }

        assertThat(processor.calls).isEqualTo(2);
        assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(status.getErrorMessage()).isEqualTo("failure 1");
        assertThat(status.getErrorCode()).isEqualTo(500);
        verify(taskService).setStatus(status);
    }

    @Test
    void doesNotProcessWhenStoppedBeforeRun() {
        var processor = new RecordingProcessor(0, 1);
        var queue = queueFor(processor);
        queue.publishMessageToQueue("k", taskJson(0));
        queue.stop();

        queue.run();

        assertThat(processor.processed).isEmpty();
    }

    @Test
    void restoresInterruptFlagWhenInterruptedWhileIdle() throws Exception {
        var processor = new RecordingProcessor(0, 1);
        var queue = queueFor(processor);
        var interrupted = new AtomicReference<Boolean>();
        var thread = new Thread(() -> {
            queue.run();
            interrupted.set(Thread.currentThread().isInterrupted());
        });
        thread.start();
        thread.interrupt();
        thread.join(5000);

        assertThat(thread.isAlive()).isFalse();
        assertThat(interrupted.get()).isTrue();
    }

    @Test
    void equalsHashCodeAndToString() {
        var processor = new RecordingProcessor(0, 1);
        var first = new MemTaskQueue<>(processor);
        var second = new MemTaskQueue<>(processor);

        // the partition is a ConcurrentLinkedQueue, which uses identity equality
        assertThat(first).isEqualTo(first).isNotEqualTo(second).isNotEqualTo(null).isNotEqualTo("x")
                .hasSameHashCodeAs(second);

        first.publishMessageToQueue("k", "m");
        assertThat(first.hashCode()).isNotEqualTo(second.hashCode());
        assertThat(first.toString()).startsWith("MemTaskQueue{").contains("key=k").contains("message=m");

        assertThat(first).isNotEqualTo(new MemTaskQueue<>(new RecordingProcessor(0, 1)));
    }
}
