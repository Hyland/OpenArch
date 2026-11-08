/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.runtime.kv;

import java.util.HashMap;
import java.util.Map;


/**
 * Initialization parameters for a key/value store provider.
 *
 * @since 9.1
 */
public class KeyValueStoreProviderConfiguration {

    public String name;

    public Class<? extends KeyValueStoreProvider> klass;

    /**
     * An optional namespace that may be used to disambiguate otherwise similar descriptors (in particular, copies).
     *
     * @since 10.10
     */
    public String namespace;

    public Map<String, String> properties = new HashMap<>();

    /**
     * Whether the operations of this store must take part in the transaction of the underlying storage running in the
     * same thread, and therefore be committed or rolled back together with it.
     * <p>
     * Only stores whose implementation supports transactions may be declared transactional.
     */
    public boolean transactional;
    /**
     * Empty constructor.
     */
    public KeyValueStoreProviderConfiguration() {
    }

    /**
     * Copy constructor.
     *
     * @since 10.10
     */
    public KeyValueStoreProviderConfiguration(KeyValueStoreProviderConfiguration other) {
        name = other.name;
        klass = other.klass;
        namespace = other.namespace;
        properties.putAll(other.properties);
        transactional = other.transactional;
    }

}
