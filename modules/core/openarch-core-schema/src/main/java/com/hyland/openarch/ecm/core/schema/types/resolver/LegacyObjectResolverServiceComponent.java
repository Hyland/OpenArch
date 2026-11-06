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
package com.hyland.openarch.ecm.core.schema.types.resolver;

import java.util.HashMap;
import java.util.Map;

import com.hyland.openarch.runtime.model.DefaultComponent;

/** Adapts the legacy resolver extension registry to the plain resolver service. */
public class LegacyObjectResolverServiceComponent extends DefaultComponent {

    private static final String XP = "resolvers";

    private volatile ObjectResolverService service = new ObjectResolverServiceImpl(Map.of());

    @Override
    public void start() {
        Map<String, Class<? extends ObjectResolver>> resolverClasses = new HashMap<>();
        for (ObjectResolverDescriptor descriptor : this.<ObjectResolverDescriptor>getRegistryContributions(XP)) {
            if (descriptor.getResolver() != null) {
                resolverClasses.put(descriptor.getType(), descriptor.getResolver());
            }
        }
        service = new ObjectResolverServiceImpl(resolverClasses);
    }

    @Override
    public <T> T getAdapter(Class<T> adapter) {
        return adapter.isInstance(service) ? adapter.cast(service) : null;
    }
}
