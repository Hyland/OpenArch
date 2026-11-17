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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.message.Task;
import com.hyland.openarch.async.tasks.executors.DummyTask;
import com.hyland.openarch.runtime.kv.KeyValueServiceImpl;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;

/**
 * Plain unit test (no OpenArch runtime bootstrap) for the runner-shutdown fan-out in
 * {@link TaskServiceImpl#close}.
 */
class TaskServiceImplBeforeRuntimeStopTest {

    private static final int RUNNER_COUNT = 10;

    private static final long PER_RUNNER_STOP_DELAY_MS = 300;

    private static TaskServiceImpl service(KeyValueServiceImpl stores, TaskRunnerFactory factory, int runnerCount) {
        List<TaskProcessorConfiguration<?>> processors = new ArrayList<>();
        for (int i = 0; i < runnerCount; i++) {
            String name = "queue-" + i;
            processors.add(new TaskProcessorConfiguration<>(new TaskProcessor<DummyTask>() {
                @Override
                public String getName() {
                    return name;
                }

                @Override
                public Class<DummyTask> getTaskClass() {
                    return DummyTask.class;
                }

                @Override
                public void process(DummyTask task) {
                }
            }));
        }
        var service = new TaskServiceImpl(processors, factory, stores, () -> null, null);
        service.start();
        return service;
    }

    private static KeyValueServiceImpl stores() {
        return new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
    }

    @Test
    void stopsAllRunnersConcurrentlyRatherThanSerially() throws Exception {
        CountDownLatch allStopsStarted = new CountDownLatch(RUNNER_COUNT);
        AtomicInteger stoppedCount = new AtomicInteger();
        var factory = new TaskRunnerFactory() {
            @Override
            public <T extends Task> TaskRunner<T> createRunner(TaskService service) {
                return new SlowTaskRunner<>(allStopsStarted, stoppedCount);
            }
        };
        var stores = stores();
        try {
            var service = service(stores, factory, RUNNER_COUNT);
            try {
                long start = System.nanoTime();
                service.stop();
                long elapsedMs = (System.nanoTime() - start) / 1_000_000;
                assertThat(stoppedCount.get()).isEqualTo(RUNNER_COUNT);
                // A serial shutdown would wait for the full latch timeout once per runner.
                assertThat(elapsedMs).isLessThan(RUNNER_COUNT * PER_RUNNER_STOP_DELAY_MS / 2);
            } finally {
                service.stop();
            }
        } finally {
            stores.stop();
        }
    }

    @Test
    void aRunnerThrowingDuringStopDoesNotPreventOthersFromStopping() throws Exception {
        AtomicInteger stoppedCount = new AtomicInteger();
        var created = new AtomicInteger();
        var factory = new TaskRunnerFactory() {
            @Override
            public <T extends Task> TaskRunner<T> createRunner(TaskService service) {
                return created.getAndIncrement() == 0 ? new ThrowingTaskRunner<>()
                        : new SlowTaskRunner<>(new CountDownLatch(0), stoppedCount);
            }
        };
        var stores = stores();
        try {
            var service = service(stores, factory, RUNNER_COUNT + 1);
            try {
                service.stop();
                assertThat(stoppedCount.get()).isEqualTo(RUNNER_COUNT);
            } finally {
                service.stop();
            }
        } finally {
            stores.stop();
        }
    }

    private static final class ThrowingTaskRunner<T extends Task> implements TaskRunner<T> {

        @Override
        public void startRunner() {
            // not used
        }

        @Override
        public void initTaskProcessor(TaskProcessor<T> processor) {
            // not used
        }

        @Override
        public void submitTask(String key, String message, boolean throwOnError) {
            // not used
        }

        @Override
        public void stopRunner() {
            throw new IllegalStateException("boom");
        }
    }

    private static final class SlowTaskRunner<T extends Task> implements TaskRunner<T> {

        @Override
        public void startRunner() {
            // not used
        }

        private final CountDownLatch allStopsStarted;

        private final AtomicInteger stoppedCount;

        SlowTaskRunner(CountDownLatch allStopsStarted, AtomicInteger stoppedCount) {
            this.allStopsStarted = allStopsStarted;
            this.stoppedCount = stoppedCount;
        }

        @Override
        public void initTaskProcessor(TaskProcessor<T> processor) {
            // not used
        }

        @Override
        public void submitTask(String key, String message, boolean throwOnError) {
            // not used
        }

        @Override
        public void stopRunner() {
            allStopsStarted.countDown();
            try {
                allStopsStarted.await(2, TimeUnit.SECONDS);
                // A latch that's never released blocks for the full timeout, standing in for the delay a
                // real stopRunner() would take, without a raw Thread.sleep in test code.
                new CountDownLatch(1).await(PER_RUNNER_STOP_DELAY_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            stoppedCount.incrementAndGet();
        }
    }
}
