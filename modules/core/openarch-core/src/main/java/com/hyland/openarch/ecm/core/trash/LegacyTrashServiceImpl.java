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
package com.hyland.openarch.ecm.core.trash;

import java.util.function.Consumer;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.runtime.api.Framework;

/** Provides Framework services for legacy trash-service construction. */
public class LegacyTrashServiceImpl extends TrashServiceImpl {

    @Override
    protected void doPrivileged(String repositoryName, Consumer<CoreSession> operation) {
        CoreInstance.doPrivileged(repositoryName, operation);
    }

    @Override
    protected TaskService getTaskService() {
        return Framework.getService(TaskService.class);
    }

    @Override
    protected EventService getEventService() {
        return Framework.getService(EventService.class);
    }
}
