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
package com.hyland.openarch.ecm.core.mongodb.kv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.mongodb.kv.config.MongoDBKeyValueAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;

class LegacyMongoDBKeyValueConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(MongoDBKeyValueAutoConfiguration.class,
                    KeyValueAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void defersSpringConnectionUntilStoreCreationAndClosesTheSpringOwnedProvider() {
        var connection = mock(MongoDBConnectionService.class);
        var database = mock(MongoDatabase.class);
        @SuppressWarnings("unchecked")
        MongoCollection<Document> collection = mock(MongoCollection.class);
        when(connection.getDatabase()).thenReturn(database);
        when(database.getCollection("kv.named")).thenReturn(collection);
        var store = new AtomicReference<MongoDBKeyValueStore>();
        var resolutions = new AtomicInteger();
        try (var framework = mockStatic(Framework.class)) {
            runner.withBean(MongoDBConnectionService.class, () -> {
                resolutions.incrementAndGet();
                return connection;
            }, definition -> definition.setLazyInit(true)).run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(KeyValueStoreConfiguration.class);
                assertThat(resolutions.get()).isZero();
                store.set((MongoDBKeyValueStore) context.getBean(KeyValueService.class).getKeyValueStore("named"));
                assertThat(store.get().coll).isSameAs(collection);
                assertThat(resolutions.get()).isEqualTo(1);
                framework.verifyNoInteractions();
            });
        }
        assertThat(store.get().coll).isNull();
    }

    @Test
    void applicationDefaultStoreSuppressesTheCompatibilityMongoFactory() {
        try (var framework = mockStatic(Framework.class)) {
            runner.withBean("defaultKeyValueStoreConfiguration", KeyValueStoreConfiguration.class,
                    () -> new KeyValueStoreConfiguration("default", MemKeyValueStore::new)).run(context -> {
                        assertThat(context).hasNotFailed().hasSingleBean(KeyValueStoreConfiguration.class);
                        assertThat(context.getBean(KeyValueService.class).getKeyValueStore("named"))
                                .isInstanceOf(MemKeyValueStore.class);
                        framework.verifyNoInteractions();
                    });
        }
    }
}
