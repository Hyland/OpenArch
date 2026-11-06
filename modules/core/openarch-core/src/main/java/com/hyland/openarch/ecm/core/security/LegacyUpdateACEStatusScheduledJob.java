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
package com.hyland.openarch.ecm.core.security;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.scheduler.ScheduledJob;

/** Provides Framework dependencies for the legacy ACE-status schedule. */
public class LegacyUpdateACEStatusScheduledJob implements ScheduledJob {

    public LegacyUpdateACEStatusScheduledJob() {
    }

    @Override
    public void run() {
        TaskService tasks = LegacySecurityServices.tasks();
        RepositoryManager repositories = LegacySecurityServices.repositoryManager();
        new UpdateACEStatusScheduledJob(tasks, repositories).run();
    }
}
