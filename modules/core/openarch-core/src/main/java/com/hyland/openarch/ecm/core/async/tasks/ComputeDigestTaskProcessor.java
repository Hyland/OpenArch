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
package com.hyland.openarch.ecm.core.async.tasks;

import static com.hyland.openarch.async.tasks.TaskStatus.State.COMPLETED;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.blob.ComputeDigestHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Supplier;

public class ComputeDigestTaskProcessor implements TaskProcessor<ComputeDigestTask> {

    public static final String COMPUTE_DIGEST_TASK_NAME = "computeDigest";

    private static final Logger log = LoggerFactory.getLogger(ComputeDigestTaskProcessor.class);

    private final Supplier<TaskService> tasks;

    private final BiFunction<String, String, ComputeDigestHelper> digests;

    public ComputeDigestTaskProcessor(Supplier<TaskService> tasks,
            BiFunction<String, String, ComputeDigestHelper> digests) {
        this.tasks = Objects.requireNonNull(tasks);
        this.digests = Objects.requireNonNull(digests);
    }

    public ComputeDigestTaskProcessor(TaskProcessorServices services,
            BiFunction<String, String, ComputeDigestHelper> digests) {
        this(Objects.requireNonNull(services).tasks(), digests);
    }

    protected ComputeDigestHelper getComputeDigestHelper(ComputeDigestTask task) {
        return Objects.requireNonNull(digests, "Digest helper factory is not configured")
                .apply(task.getBlobProviderId(), task.getKey());
    }

    protected TaskService getTaskService() {
        return tasks.get();
    }

    @Override
    public String getName() {
        return COMPUTE_DIGEST_TASK_NAME;
    }

    @Override
    public Class<ComputeDigestTask> getTaskClass() {
        return ComputeDigestTask.class;
    }

    @Override
    public void process(ComputeDigestTask task) {
        log.debug("Start compute digest task");
        try {
            ComputeDigestHelper helper = getComputeDigestHelper(task);
            helper.computeAndReplaceDigest();
        } catch (RepositoryException e) {
            e.addInfo("For blob provider: " + task.getBlobProviderId() + " and key: " + task.getKey());
            throw e;
        }
        // Update the status of the indexing task
        var asyncTasksService = getTaskService();
        var status = asyncTasksService.getStatus(task.getTaskId());
        status.addProcessed(1);
        status.setState(COMPLETED);
        asyncTasksService.setStatus(status);
    }
}
