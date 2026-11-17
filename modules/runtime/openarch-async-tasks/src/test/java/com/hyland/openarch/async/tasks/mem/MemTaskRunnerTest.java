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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskServiceImpl;
import com.hyland.openarch.async.tasks.executors.DummyTask;

class MemTaskRunnerTest {

    @Test
    void stopWaitsForTheWorkerToFinishBeforeReturning() throws Exception {
        var processing = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var stopping = new CountDownLatch(1);
        var runner = new MemTaskRunner<DummyTask>(mock(TaskService.class)) {
            @Override
            public void stopRunner() {
                stopping.countDown();
                super.stopRunner();
            }
        };
        runner.initTaskProcessor(new TaskProcessor<>() {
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
                processing.countDown();
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("test did not release worker");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
        });
        try {
            runner.submitTask("dummyTaskId", TaskServiceImpl.MAPPER.writeValueAsString(new DummyTask("node", 0L)), false);
            assertThat(runner.threadQueue).isNull();
            assertThat(processing.getCount()).isEqualTo(1);
            runner.startRunner();
            assertThat(processing.await(2, TimeUnit.SECONDS)).isTrue();
            var stopped = CompletableFuture.runAsync(runner::stopRunner);
            assertThat(stopping.await(2, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> stopped.get(100, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            release.countDown();
            stopped.get(2, TimeUnit.SECONDS);
            assertThat(runner.threadQueue.isTerminated()).isTrue();
        } finally {
            release.countDown();
            runner.stopRunner();
        }
    }
}
