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
package com.hyland.openarch.ecm.core.mongodb.kv.config;

import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.mongodb.kv.MongoDBKeyValueStore;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;

/** MongoDB-backed default key/value store with deferred compatibility connections. */
@AutoConfiguration(after = RepositoryMongoDBAutoConfiguration.class, before = KeyValueAutoConfiguration.class)
public class MongoDBKeyValueAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnBean(MongoDBConnectionService.class)
    @ConditionalOnMissingBean(name = "defaultKeyValueStoreConfiguration")
    public KeyValueStoreConfiguration defaultKeyValueStoreConfiguration(MongoDBConnectionService connection) {
        return new KeyValueStoreConfiguration(DefaultKeyValueService.DEFAULT_STORE_ID,
                () -> new MongoDBKeyValueStore(connection), null,
                Map.of(MongoDBKeyValueStore.COLLECTION_PROP, MongoDBKeyValueStore.COLLECTION_DEFAULT), false);
    }

    @Bean(name = "defaultKeyValueStoreConfiguration")
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    @ConditionalOnMissingBean(name = "defaultKeyValueStoreConfiguration")
    KeyValueStoreConfiguration legacyDefaultKeyValueStoreConfiguration(
            ObjectProvider<MongoDBConnectionService> connection) {
        return new KeyValueStoreConfiguration(DefaultKeyValueService.DEFAULT_STORE_ID,
                () -> new MongoDBKeyValueStore(connection.getObject()), null,
                Map.of(MongoDBKeyValueStore.COLLECTION_PROP, MongoDBKeyValueStore.COLLECTION_DEFAULT), false);
    }
}
