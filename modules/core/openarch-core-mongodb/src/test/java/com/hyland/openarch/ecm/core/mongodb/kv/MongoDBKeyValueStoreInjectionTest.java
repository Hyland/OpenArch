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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.mongodb.kv.config.MongoDBKeyValueAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueStoreDescriptor;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.ReplaceOptions;

@ExtendWith(MockitoExtension.class)
class MongoDBKeyValueStoreInjectionTest {

    @Mock
    MongoDBConnectionService mongoService;

    @Mock
    MongoDatabase database;

    @Mock
    MongoCollection<Document> collection;

    @Mock
    ClientSession session;

    @Test
    void initializesUsingTheInjectedServiceWithoutAFramework() {
        assertThat(Framework.isInitialized()).isFalse();
        MongoDBKeyValueStore store = initialize(false);
        assertThat(store.coll).isSameAs(collection);
        verify(collection).createIndex(eq(new Document("ttl", 1.0)), any(IndexOptions.class));
        store.close();
        assertThat(store.coll).isNull();
        verify(mongoService, never()).getClient();
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void nontransactionalWritesDoNotAcquireASession() {
        MongoDBKeyValueStore store = initialize(false);
        store.put("key", "value");
        verify(collection).replaceOne(any(Bson.class), eq(new Document("v", "value")), any(ReplaceOptions.class));
        verify(mongoService, never()).getOrCreateSession();
    }

    @Test
    void transactionalWritesUseTheInjectedSharedSession() {
        MongoDBKeyValueStore store = initialize(true);
        when(mongoService.getOrCreateSession()).thenReturn(session);
        store.put("key", "value");
        verify(collection).replaceOne(eq(session), any(Bson.class), eq(new Document("v", "value")),
                any(ReplaceOptions.class));
    }

    @Test
    void preservesTheMissingTransactionFailure() {
        MongoDBKeyValueStore store = initialize(true);
        var failure = new IllegalStateException("No active transaction");
        when(mongoService.getOrCreateSession()).thenThrow(failure);
        assertThatThrownBy(() -> store.put("key", "value")).isInstanceOf(IllegalStateException.class)
                                                         .hasMessageContaining("store")
                                                         .hasCause(failure);
    }

    @Test
    void supportsSpringOwnedStoreFactoriesAndCleanup() {
        when(mongoService.getDatabase()).thenReturn(database);
        when(database.getCollection("custom.named")).thenReturn(collection);
        var provider = new AtomicReference<MongoDBKeyValueStore>();
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class))
                                      .withBean(MongoDBConnectionService.class, () -> mongoService)
                                      .withBean(KeyValueStoreConfiguration.class,
                                              () -> new KeyValueStoreConfiguration("default", () -> {
                                                  var store = new MongoDBKeyValueStore(mongoService);
                                                  provider.set(store);
                                                  return store;
                                              }, null, Map.of("collection", "custom"), false))
                                      .run(context -> {
                                          assertThat(context).hasNotFailed();
                                          var service = context.getBean(KeyValueService.class);
                                          assertThat(service.getKeyValueStore("named")).isSameAs(provider.get());
                                          assertThat(provider.get().coll).isSameAs(collection);
                                          assertThat(Framework.isInitialized()).isFalse();
                                      });
        assertThat(provider.get().coll).isNull();
        verify(mongoService, never()).getClient();
    }

    @Test
    void nativeConfigurationUsesMongoDBForTheDefaultStore() {
        when(mongoService.getDatabase()).thenReturn(database);
        when(database.getCollection("kv.default")).thenReturn(collection);
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                        MongoDBKeyValueAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.runtime.api"))
                .withBean(MongoDBConnectionService.class, () -> mongoService)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThatThrownBy(() -> context.getClassLoader()
                            .loadClass("com.hyland.openarch.runtime.api.Framework"))
                                    .isInstanceOf(ClassNotFoundException.class);
                    var service = context.getBean(KeyValueService.class);
                    assertThat(service.getKeyValueStore("default")).isInstanceOf(MongoDBKeyValueStore.class);
                    verify(collection).createIndex(eq(new Document("ttl", 1.0)), any(IndexOptions.class));
                });
    }

    @Test
    void compatibilityConfigurationDefersMongoDBConnections() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MongoDBKeyValueAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(MongoDBConnectionService.class, () -> mongoService)
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(KeyValueStoreConfiguration.class));
    }

    @Test
    void rejectsANullInjectedDependency() {
        assertThatThrownBy(() -> new MongoDBKeyValueStore(null)).isInstanceOf(NullPointerException.class)
                                                              .hasMessageContaining("connection service");
    }

    private MongoDBKeyValueStore initialize(boolean transactional) {
        when(mongoService.getDatabase()).thenReturn(database);
        when(database.getCollection("kv.store")).thenReturn(collection);
        var descriptor = new KeyValueStoreDescriptor();
        descriptor.name = "store";
        descriptor.transactional = transactional;
        var store = new MongoDBKeyValueStore(mongoService);
        store.initialize(descriptor);
        return store;
    }
}
