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
package com.hyland.openarch.runtime.cluster;

import com.hyland.openarch.runtime.model.DefaultComponent;

/** Bridges legacy component lifecycle to the plain basic cluster service. */
public class LegacyBasicClusterServiceComponent extends DefaultComponent {

    private BasicClusterService service;

    @Override
    public int getApplicationStartedOrder() {
        return BasicClusterService.APPLICATION_STARTED_ORDER;
    }

    @Override
    public void start() {
        var enabled = LegacyClusterApiRuntimeServices.isBooleanPropertyTrue(ClusterService.CLUSTERING_ENABLED_OLD_PROP);
        var nodeId = LegacyClusterApiRuntimeServices.getProperty(ClusterService.NODE_ID_OLD_PROP);
        service = new BasicClusterService(enabled, nodeId);
        service.start();
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return service != null && adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}
