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
package com.hyland.openarch.runtime.kv.config;

import java.util.ArrayList;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;

/**
 * Spring-native key/value service assembly. Import explicitly with {@code @ImportAutoConfiguration} in runtime-free
 * applications and tests. Not auto-discovered while hybrid applications still own the service through XML.
 */
@AutoConfiguration
public class KeyValueAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(KeyValueService.class)
    public DefaultKeyValueService keyValueService(ObjectProvider<KeyValueStoreConfiguration> configurations) {
        var stores = new ArrayList<>(configurations.stream().toList());
        if (stores.stream().noneMatch(store -> DefaultKeyValueService.DEFAULT_STORE_ID.equals(store.name()))) {
            stores.add(new KeyValueStoreConfiguration(DefaultKeyValueService.DEFAULT_STORE_ID, MemKeyValueStore::new));
        }
        return new DefaultKeyValueService(stores);
    }
}
