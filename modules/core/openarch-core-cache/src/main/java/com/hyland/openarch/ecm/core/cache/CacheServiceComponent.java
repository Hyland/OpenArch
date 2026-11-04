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
package com.hyland.openarch.ecm.core.cache;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.model.Component;
import com.hyland.openarch.runtime.model.DefaultComponent;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.pubsub.PubSubService;

/** Legacy lifecycle, registry, and repository-relative startup ordering adapter. */
public class CacheServiceComponent extends DefaultComponent {

    private final CacheServiceImpl service = new CacheServiceImpl(this::legacyRegistry,
            () -> Framework.getService(ClusterService.class), () -> Framework.getService(PubSubService.class), null);

    private MapRegistry legacyRegistry() {
        return Framework.getRuntime().getComponentManager()
                        .<MapRegistry> getExtensionPointRegistry("com.hyland.openarch.ecm.core.cache.CacheService",
                                CacheServiceImpl.XP_CACHES)
                        .orElseThrow(() -> new IllegalStateException("No cache registry"));
    }

    @Override
    public int getApplicationStartedOrder() {
        Component repository = Framework.getRuntime().getComponent(RepositoryManager.REPOSITORY_COMPONENT_NAME);
        return repository == null ? super.getApplicationStartedOrder() : repository.getApplicationStartedOrder() - 5;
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
    public void deactivate() {
        service.close();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}
