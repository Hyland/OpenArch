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
package com.hyland.openarch.opensearch;

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.model.ComponentManager;
import com.hyland.openarch.runtime.model.DefaultComponent;

/** Temporary legacy index/parser contribution access and runtime-start ordering. */
public class OpenSearchServiceComponent extends DefaultComponent implements ComponentManager.Listener {

    private final OpenSearchServiceImpl service = new OpenSearchServiceImpl(
            () -> this.<MapRegistry>getExtensionPointRegistry("openSearchIndex").getContributions(),
            () -> this.<MapRegistry>getExtensionPointRegistry("embeddingsParser").getContributions());

    @Override
    public int getApplicationStartedOrder() {
        return Framework.getRuntime().getComponent(RepositoryManager.REPOSITORY_COMPONENT_NAME)
                .getApplicationStartedOrder() / 2;
    }

    @Override
    public void start() {
        service.start();
    }

    @Override
    public void stop() {
        service.stop();
    }

    @Override
    public void afterRuntimeStart(ComponentManager manager) {
        service.reindexOnStartup();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}
