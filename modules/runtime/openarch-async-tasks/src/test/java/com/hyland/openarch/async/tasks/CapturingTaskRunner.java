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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.hyland.openarch.async.tasks.message.Task;

/**
 * Fake {@link TaskRunner} recording the messages handed over by {@link TaskServiceImpl#submitTask}, so tests can
 * inspect the serialized CloudEvent without any broker.
 * <p>
 */
public class CapturingTaskRunner<T extends Task> implements TaskRunner<T> {

    /** Messages received by {@link #submitTask}, in submission order. */
    public static final List<String> MESSAGES = new CopyOnWriteArrayList<>();

    /** Keys received by {@link #submitTask}, in submission order. */
    public static final List<String> KEYS = new CopyOnWriteArrayList<>();

    @Override
    public void initTaskProcessor(TaskProcessor<T> processor) {
        // no-op: this fake runner never dispatches to a real processor
    }

    @Override
    public void startRunner() {
        // no-op: this fake runner never dispatches to a real processor
    }

    @Override
    public void submitTask(String key, String message, boolean throwOnError) {
        KEYS.add(key);
        MESSAGES.add(message);
    }

    @Override
    public void stopRunner() {
        // no-op
    }

    /** Clears everything recorded so far. */
    public static void reset() {
        KEYS.clear();
        MESSAGES.clear();
    }
}
