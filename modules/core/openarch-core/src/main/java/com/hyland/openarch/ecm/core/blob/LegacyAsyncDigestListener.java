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
package com.hyland.openarch.ecm.core.blob;

import java.util.Map;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.services.event.Event;
import com.hyland.openarch.runtime.services.event.EventListener;

/** Provides task-service lookup for the legacy XML event-listener contribution. */
public class LegacyAsyncDigestListener extends AsyncDigestListener implements EventListener {

    public LegacyAsyncDigestListener() {
        super(Framework.getService(TaskService.class));
    }

    @Override
    public void handleEvent(Event event) {
        Map<?, ?> data = (Map<?, ?>) event.getData();
        handleDigest((String) data.get("blobProviderId"), (String) data.get("key"));
    }
}
