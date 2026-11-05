/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/) and others.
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

import com.hyland.openarch.common.xmap.registry.SingleRegistry;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.idempotency.IdempotencyHandler;
import com.hyland.openarch.runtime.kv.KeyValueService;

/** Provides Framework access for legacy cluster and idempotency construction. */
public final class LegacyClusterApiRuntimeServices {

    private LegacyClusterApiRuntimeServices() {
    }

    public static SingleRegistry clusterNodeRegistry() {
        return Framework.getRuntime()
                .getComponentManager()
                .<SingleRegistry> getExtensionPointRegistry(BasicClusterService.COMPONENT_NAME, BasicClusterService.XP_CONFIG)
                .orElseThrow(() -> new IllegalArgumentException("Unknown registry for extension point '%s--%s'"
                        .formatted(BasicClusterService.COMPONENT_NAME, BasicClusterService.XP_CONFIG)));
    }

    public static boolean isBooleanPropertyTrue(String name) {
        return Framework.isBooleanPropertyTrue(name);
    }

    public static String getProperty(String name) {
        return Framework.getProperty(name);
    }

    public static KeyValueService keyValueService() {
        return Framework.getService(KeyValueService.class);
    }

    public static IdempotencyHandler idempotencyHandler() {
        return IdempotencyHandler.instance();
    }
}
