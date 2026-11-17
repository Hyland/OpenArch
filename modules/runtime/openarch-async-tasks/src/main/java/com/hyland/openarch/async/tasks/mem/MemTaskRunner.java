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
package com.hyland.openarch.async.tasks.mem;

import static java.util.concurrent.Executors.newSingleThreadExecutor;

import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskRunner;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.Task;

public class MemTaskRunner<T extends Task> implements TaskRunner<T> {

    private static final Logger log = LoggerFactory.getLogger(MemTaskRunner.class);

    private final TaskService taskService;

    protected ExecutorService threadQueue;

    private MemTaskQueue<T> queue;

    public MemTaskRunner(TaskService taskService) {
        this.taskService = Objects.requireNonNull(taskService);
    }

    @Override
    public void initTaskProcessor(TaskProcessor<T> processor) {
        this.queue = new MemTaskQueue<>(processor, taskService);
    }

    @Override
    public synchronized void startRunner() {
        if (threadQueue != null && !threadQueue.isTerminated()) {
            return;
        }
        queue.stop = false;
        threadQueue = newSingleThreadExecutor();
        threadQueue.submit(queue);
        threadQueue.shutdown();
    }

    @Override
    public void submitTask(String key, String message, boolean throwOnError) {
        // throwOnError unused
        queue.publishMessageToQueue(key, message);
    }

    @Override
    public void stopRunner() {
        if (queue != null) {
            queue.stop();
        }
        if (threadQueue != null) {
            try {
                if (!threadQueue.awaitTermination(10, TimeUnit.SECONDS)) {
                    threadQueue.shutdownNow();
                    log.warn("Timed out waiting for memory task runner to stop");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                threadQueue.shutdownNow();
                log.warn("Interrupted while stopping memory task runner", e);
            }
        }
    }
}
