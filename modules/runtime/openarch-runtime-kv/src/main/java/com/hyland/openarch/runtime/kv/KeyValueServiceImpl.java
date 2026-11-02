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

import com.hyland.openarch.runtime.model.DefaultComponent;

/**
 * Legacy component adapter for the Key/Value Service.
 *
 * @since 9.1
 */
public class KeyValueServiceImpl extends DefaultComponent implements KeyValueService {

    public static final String XP_CONFIG = "configuration";

    public static final String DEFAULT_STORE_ID = DefaultKeyValueService.DEFAULT_STORE_ID;

    public static final int APPLICATION_STARTED_ORDER = -500;

    private DefaultKeyValueService service;

    @Override
    public int getApplicationStartedOrder() {
        return APPLICATION_STARTED_ORDER;
    }

    @Override
    public synchronized void start() {
        service = new DefaultKeyValueService(this.<KeyValueStoreDescriptor> getRegistryContributions(XP_CONFIG)
                                                .stream()
                                                .map(KeyValueServiceImpl::configuration)
                                                .toList());
    }

    private static KeyValueStoreConfiguration configuration(KeyValueStoreDescriptor descriptor) {
        return new KeyValueStoreConfiguration(descriptor.name, () -> {
            try {
                return descriptor.klass.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot create key/value store provider: " + descriptor.name, e);
            }
        }, descriptor.namespace, descriptor.properties, descriptor.transactional);
    }

    @Override
    public synchronized void stop() throws InterruptedException {
        if (service != null) {
            try {
                service.close();
            } finally {
                service = null;
            }
        }
    }

    @Override
    public synchronized KeyValueStore getKeyValueStore(String name) {
        if (service == null) {
            throw new IllegalStateException("Key/value component is not started");
        }
        return service.getKeyValueStore(name);
    }

}
