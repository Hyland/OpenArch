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
package com.hyland.openarch.ecm.core.repository;

import com.hyland.openarch.runtime.model.ComponentManager;
import com.hyland.openarch.runtime.model.ComponentStartOrders;
import com.hyland.openarch.runtime.model.DefaultComponent;

/** Legacy lifecycle adapter, preserving creation before post-start content initialization. */
public class LegacyRepositoryServiceComponent extends DefaultComponent implements ComponentManager.Listener {

    private final RepositoryService service = new LegacyRepositoryService();

    @Override
    public int getApplicationStartedOrder() {
        return ComponentStartOrders.REPOSITORY;
    }

    @Override
    public void start() {
        service.start();
    }

    @Override
    public void afterRuntimeStart(ComponentManager manager) {
        service.initRepositories();
    }

    @Override
    public void stop() {
        service.stop();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}
