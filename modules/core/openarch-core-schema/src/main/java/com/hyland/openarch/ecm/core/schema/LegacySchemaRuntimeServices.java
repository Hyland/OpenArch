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
package com.hyland.openarch.ecm.core.schema;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.runtime.api.Framework;

/** Provides Framework dependencies for legacy schema construction and constraint conversion. */
public final class LegacySchemaRuntimeServices {

    private LegacySchemaRuntimeServices() {
    }

    public static ModelRegistry modelRegistry() {
        return Framework.getRuntime()
                        .getComponentManager()
                        .<ModelRegistry> getExtensionPointRegistry(TypeServiceImpl.COMPONENT_NAME,
                                TypeServiceImpl.XP_MODEL)
                        .orElseThrow(() -> new IllegalStateException("No model registry"));
    }

    public static ConfigurationService configuration() {
        return Framework.getService(ConfigurationService.class);
    }

    public static ObjectResolverService objectResolvers() {
        return Framework.getService(ObjectResolverService.class);
    }
}
