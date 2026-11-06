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
package com.hyland.openarch.ecm.core.event;

import com.hyland.openarch.runtime.model.DefaultComponent;

/** Legacy lifecycle adapter; stop/restart retains the executor until final deactivation. */
public class LegacyEventServiceComponent extends DefaultComponent {

    private final EventServiceImpl service = new LegacyEventServiceImpl();

    @Override
    public int getApplicationStartedOrder() {
        return EventServiceImpl.APPLICATION_STARTED_ORDER;
    }

    @Override
    public void start() {
        service.start();
    }

    @Override
    public void deactivate() {
        service.close();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}
