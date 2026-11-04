/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;

/**
 * Basic configuration for a blob store.
 *
 * @since 11.1
 */
public abstract class AbstractBlobStoreConfiguration extends PropertyBasedConfiguration {

    public final String namespace;

    protected AbstractBlobStoreConfiguration(String systemPropertyPrefix, Map<String, String> properties) {
        this(systemPropertyPrefix, properties, LegacyCoreApiRuntimeServices::property);
    }

    protected AbstractBlobStoreConfiguration(String systemPropertyPrefix, Map<String, String> properties,
            Function<String, String> deploymentProperties) {
        super(systemPropertyPrefix, properties, deploymentProperties);
        namespace = getProperty(BlobProviderDescriptor.NAMESPACE);
    }

    public Map<String, String> propertiesWithNamespace(String ns) {
        Map<String, String> newProperties = new HashMap<>(properties);
        String newNamespace;
        if (namespace == null) {
            newNamespace = ns;
        } else {
            newNamespace = namespace + '/' + ns;
        }
        newProperties.put(BlobProviderDescriptor.NAMESPACE, newNamespace);
        return newProperties;
    }
}
