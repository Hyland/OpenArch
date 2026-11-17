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

import com.hyland.openarch.async.tasks.message.Task;
import com.hyland.openarch.common.utils.BatchUtils;
import com.hyland.openarch.common.utils.TooLargeException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Fake {@link TaskRunner} used to test how {@link TaskServiceImpl#submitTask} reacts to failures raised
 * synchronously by the runner, in particular whether {@link TooLargeException} is
 * propagated unwrapped (as required by {@link BatchUtils#tryWithSplit}) or swallowed into a
 * generic {@link RepositoryException}.
 * <p>
 * Created through an injected {@link TaskRunnerFactory}; failure state belongs to the calling test context.
 */
public class ThrowingTaskRunner<T extends Task> implements TaskRunner<T> {

    private final Supplier<RuntimeException> failures;

    public ThrowingTaskRunner(Supplier<RuntimeException> failures) {
        this.failures = Objects.requireNonNull(failures);
    }

    @Override
    public void initTaskProcessor(TaskProcessor<T> processor) {
        // no-op: this fake runner never dispatches to a real processor
    }

    @Override
    public void startRunner() {
        // no-op
    }

    @Override
    public void submitTask(String key, String message, boolean throwOnError) {
        var failure = failures.get();
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public void stopRunner() {
        // no-op
    }
}
