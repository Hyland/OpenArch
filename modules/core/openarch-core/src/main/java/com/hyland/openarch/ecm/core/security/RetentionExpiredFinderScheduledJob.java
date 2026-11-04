/*
 * (C) Copyright 2019-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.security;

import static com.hyland.openarch.ecm.core.async.tasks.RetentionExpiredBatchTaskProcessor.BATCH_RETENTION_EXPIRED_TASK_NAME;

import java.time.Instant;
import java.util.Objects;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.security.SecurityConstants;
import com.hyland.openarch.ecm.core.scheduler.ScheduledJob;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.ScrollerTask;

/**
 * Listener triggering the check of expired retentions.
 *
 * @since 11.1
 */
public class RetentionExpiredFinderScheduledJob implements ScheduledJob {

    public static final String QUERY = "SELECT * FROM SysContent, SysRelation"
            + " WHERE sysgov_retainUntil < TIMESTAMP '%s'";

    private final TaskService tasks;

    private final RepositoryManager repositories;

    protected RetentionExpiredFinderScheduledJob() {
        tasks = null;
        repositories = null;
    }

    public RetentionExpiredFinderScheduledJob(TaskService tasks, RepositoryManager repositories) {
        this.tasks = Objects.requireNonNull(tasks);
        this.repositories = Objects.requireNonNull(repositories);
    }

    @Override
    public void run() {
        TaskService service = getTaskService();
        var names = getRepositoryNames();

        Instant now = Instant.now();
        String nxql = String.format(QUERY, now);

        for (String repositoryName : names) {
            // Force the timestamp to be null as it is not related to a cache invalidation
            ScrollerTask task = new ScrollerTask.Builder(BATCH_RETENTION_EXPIRED_TASK_NAME, nxql, repositoryName,
                    SecurityConstants.SYSTEM_USERNAME).withTimestamp(null).build();
            service.submitTask(task);
        }
    }

    protected TaskService getTaskService() {
        return Objects.requireNonNull(tasks, "Task service is not configured");
    }

    protected Iterable<String> getRepositoryNames() {
        return Objects.requireNonNull(repositories, "Repository manager is not configured").getRepositoryNames();
    }

}
