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
package com.hyland.openarch.ecm.core.security;

import java.util.LinkedHashMap;
import java.util.Map;

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.runtime.api.Framework;

/** Provides permission contributions for legacy security-service construction. */
public class LegacySecurityServiceImpl extends SecurityServiceImpl {

    @Override
    protected Map<String, PermissionConfiguration> getPermissionConfigurations() {
        MapRegistry registry = Framework.getRuntime().getComponentManager()
                .<MapRegistry> getExtensionPointRegistry("com.hyland.openarch.ecm.core.security.SecurityService",
                        "permissions")
                .orElseThrow(() -> new IllegalStateException("No permission registry"));
        Map<String, PermissionConfiguration> permissions = new LinkedHashMap<>();
        for (PermissionDescriptor descriptor : registry.<PermissionDescriptor> getContributionValues()) {
            permissions.put(descriptor.getName(), new PermissionConfiguration(descriptor.getName(),
                    descriptor.getSubPermissions()));
        }
        return permissions;
    }
}
