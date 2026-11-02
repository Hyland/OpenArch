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
package com.hyland.openarch.runtime.kv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class DefaultKeyValueServiceTest {

    @Test
    void createsAndCachesProvidersLazily() {
        AtomicInteger created = new AtomicInteger();
        try (var service = new DefaultKeyValueService(List.of(new KeyValueStoreConfiguration("default", () -> {
            created.incrementAndGet();
            return new MemKeyValueStore();
        })))) {
            assertEquals(0, created.get());
            KeyValueStore first = service.getKeyValueStore("first");
            assertSame(first, service.getKeyValueStore("first"));
            assertNotSame(first, service.getKeyValueStore("second"));
            assertEquals(2, created.get());
            first.put("key", "value");
            assertNull(service.getKeyValueStore("second").getString("key"));
        }
    }

    @Test
    void snapshotsConfigurationAndPassesNamedAndFallbackNamespaces() {
        var properties = new HashMap<>(Map.of("collection", "custom"));
        var configurations = new ArrayList<KeyValueStoreConfiguration>();
        configurations.add(new KeyValueStoreConfiguration("default", TrackingStore::new, "base", properties, true));
        configurations.add(new KeyValueStoreConfiguration("named", TrackingStore::new, "explicit", Map.of(), false));
        try (var service = new DefaultKeyValueService(configurations)) {
            properties.put("collection", "changed");
            configurations.clear();
            TrackingStore base = (TrackingStore) service.getKeyValueStore("default");
            TrackingStore fallback = (TrackingStore) service.getKeyValueStore("other");
            TrackingStore named = (TrackingStore) service.getKeyValueStore("named");
            assertEquals("base", base.descriptor.namespace);
            assertEquals("other", fallback.descriptor.namespace);
            assertEquals("other", fallback.descriptor.name);
            assertEquals("explicit", named.descriptor.namespace);
            assertEquals("custom", fallback.descriptor.properties.get("collection"));
            assertTrue(fallback.descriptor.transactional);
            fallback.descriptor.properties.clear();
            assertEquals("custom", base.descriptor.properties.get("collection"));
        }
    }

    @Test
    void rejectsDuplicateDefinitions() {
        var configuration = new KeyValueStoreConfiguration("default", MemKeyValueStore::new);
        var error = assertThrows(IllegalArgumentException.class,
                () -> new DefaultKeyValueService(List.of(configuration, configuration)));
        assertEquals("Duplicate key/value store configuration: default", error.getMessage());
    }

    @Test
    void reportsMissingDefaultWithoutPreventingExplicitStores() {
        try (var service = new DefaultKeyValueService(
                List.of(new KeyValueStoreConfiguration("explicit", MemKeyValueStore::new)))) {
            assertTrue(service.getKeyValueStore("explicit") instanceof MemKeyValueStore);
            var error = assertThrows(IllegalStateException.class, () -> service.getKeyValueStore("missing"));
            assertEquals("Missing configuration for default key/value store", error.getMessage());
        }
    }

    @Test
    void closesProvidersExactlyOnceAndRejectsAccessAfterClose() {
        var unused = new AtomicInteger();
        var service = new DefaultKeyValueService(List.of(
                new KeyValueStoreConfiguration("default", TrackingStore::new),
                new KeyValueStoreConfiguration("unused", () -> {
                    unused.incrementAndGet();
                    return new TrackingStore();
                })));
        TrackingStore first = (TrackingStore) service.getKeyValueStore("first");
        TrackingStore second = (TrackingStore) service.getKeyValueStore("second");
        service.close();
        service.close();
        assertEquals(1, first.closeCount);
        assertEquals(1, second.closeCount);
        assertEquals(0, unused.get());
        assertThrows(IllegalStateException.class, () -> service.getKeyValueStore("first"));
        assertThrows(IllegalStateException.class, () -> service.getKeyValueStore("third"));
    }

    @Test
    void closesAllProvidersEvenWhenCloseFails() {
        var service = new DefaultKeyValueService(List.of(new KeyValueStoreConfiguration("default", TrackingStore::new)));
        TrackingStore first = (TrackingStore) service.getKeyValueStore("first");
        TrackingStore second = (TrackingStore) service.getKeyValueStore("second");
        first.closeFailure = new IllegalStateException("first close failure");
        second.closeFailure = new IllegalStateException("second close failure");
        var error = assertThrows(IllegalStateException.class, service::close);
        assertEquals(1, error.getSuppressed().length);
        assertEquals(1, first.closeCount);
        assertEquals(1, second.closeCount);
        service.close();
        assertEquals(1, first.closeCount);
        assertEquals(1, second.closeCount);
    }

    @Test
    void closesFailedInitializationAndDoesNotCacheIt() {
        var failed = new TrackingStore();
        failed.initializeFailure = new IllegalArgumentException("initialization failure");
        failed.closeFailure = new IllegalStateException("cleanup failure");
        AtomicInteger attempts = new AtomicInteger();
        try (var service = new DefaultKeyValueService(List.of(new KeyValueStoreConfiguration("default",
                () -> attempts.getAndIncrement() == 0 ? failed : new TrackingStore())))) {
            var error = assertThrows(IllegalArgumentException.class, () -> service.getKeyValueStore("store"));
            assertSame(failed.initializeFailure, error);
            assertSame(failed.closeFailure, error.getSuppressed()[0]);
            assertEquals(1, failed.closeCount);
            assertNotSame(failed, service.getKeyValueStore("store"));
            assertEquals(2, attempts.get());
        }
    }

    @Test
    void preservesTransactionalCapabilityChecks() {
        try (var service = new DefaultKeyValueService(List.of(
                new KeyValueStoreConfiguration("default", MemKeyValueStore::new, null, Map.of(), true)))) {
            assertThrows(UnsupportedOperationException.class, () -> service.getKeyValueStore("transactional"));
        }
    }

    @Test
    void createsOneProviderForConcurrentLookups() throws Exception {
        AtomicInteger created = new AtomicInteger();
        try (var service = new DefaultKeyValueService(List.of(new KeyValueStoreConfiguration("default", () -> {
            created.incrementAndGet();
            return new MemKeyValueStore();
        }))); var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CountDownLatch(1);
            List<Future<KeyValueStore>> results = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return service.getKeyValueStore("shared");
                }));
            }
            start.countDown();
            KeyValueStore store = results.getFirst().get();
            for (Future<KeyValueStore> result : results) {
                assertSame(store, result.get());
            }
            assertEquals(1, created.get());
        }
    }

    @Test
    void validatesDefinitionsAndFactoryResults() {
        assertThrows(IllegalArgumentException.class, () -> new KeyValueStoreConfiguration(" ", MemKeyValueStore::new));
        assertThrows(NullPointerException.class, () -> new KeyValueStoreConfiguration("default", null));
        try (var service = new DefaultKeyValueService(List.of(new KeyValueStoreConfiguration("default", () -> null)))) {
            var error = assertThrows(NullPointerException.class, () -> service.getKeyValueStore("store"));
            assertEquals("Provider factory must not return null for store: store", error.getMessage());
        }
    }

    private static class TrackingStore extends MemKeyValueStore {

        KeyValueStoreDescriptor descriptor;

        int closeCount;

        RuntimeException initializeFailure;

        RuntimeException closeFailure;

        @Override
        protected boolean supportsTransactions() {
            return true;
        }

        @Override
        public void initialize(KeyValueStoreDescriptor descriptor) {
            this.descriptor = descriptor;
            super.initialize(descriptor);
            if (initializeFailure != null) {
                throw initializeFailure;
            }
        }

        @Override
        public void close() {
            closeCount++;
            if (closeFailure != null) {
                throw closeFailure;
            }
        }
    }
}
