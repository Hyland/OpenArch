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
package com.hyland.openarch.ecm.core.event.async;

import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.async.tasks.LegacyAsyncTasksRuntimeServices;

/** Provides Framework services for the legacy XML trash-task contribution. */
public class LegacyTrashBatchTaskProcessor extends TrashBatchTaskProcessor {

    public LegacyTrashBatchTaskProcessor() {
        super(LegacyAsyncTasksRuntimeServices.batchExecution());
    }

    @Override
    protected TrashService getLegacyTrashService() {
        return Framework.getService(TrashService.class);
    }

    @Override
    protected EventService getLegacyEventService() {
        return Framework.getService(EventService.class);
    }
}
