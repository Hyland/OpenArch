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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class KeyValueServiceImplTest {

    @Test
    void exposesOnlyInstantiatedStoresForCleanupWithoutReplacingProviders() {
        var service = new KeyValueServiceImpl(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        try {
            assertTrue(service.getKeyValueStores().isEmpty());
            KeyValueStore store = service.getKeyValueStore("dynamic");
            store.put("key", "value");
            var snapshot = service.getKeyValueStores();
            assertEquals(Map.of("dynamic", store), snapshot);
            assertThrows(UnsupportedOperationException.class, snapshot::clear);
            service.getKeyValueStore("later");
            assertEquals(1, snapshot.size());
            snapshot.values().forEach(KeyValueStoreProvider::clear);
            assertNull(store.getString("key"));
            assertSame(store, service.getKeyValueStore("dynamic"));
            store.put("next", "usable");
            assertEquals("usable", store.getString("next"));
        } finally {
            service.close();
        }
    }

    @Test
    void createsAndCachesProvidersLazily() {
        AtomicInteger created = new AtomicInteger();
        var service = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", () -> {
            created.incrementAndGet();
            return new MemKeyValueStore();
        })));
        try {
            assertEquals(0, created.get());
            KeyValueStore first = service.getKeyValueStore("first");
            assertSame(first, service.getKeyValueStore("first"));
            assertNotSame(first, service.getKeyValueStore("second"));
            assertEquals(2, created.get());
            first.put("key", "value");
            assertNull(service.getKeyValueStore("second").getString("key"));
        } finally {
            service.close();
        }
    }

    @Test
    void snapshotsConfigurationAndPassesNamedAndFallbackNamespaces() {
        var properties = new HashMap<>(Map.of("collection", "custom"));
        var configurations = new ArrayList<KeyValueStoreConfiguration>();
        configurations.add(new KeyValueStoreConfiguration("default", TrackingStore::new, "base", properties, true));
        configurations.add(new KeyValueStoreConfiguration("named", TrackingStore::new, "explicit", Map.of(), false));
        var service = new KeyValueServiceImpl(configurations);
        try {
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
        } finally {
            service.close();
        }
    }

    @Test
    void rejectsDuplicateDefinitions() {
        var configuration = new KeyValueStoreConfiguration("default", MemKeyValueStore::new);
        var error = assertThrows(IllegalArgumentException.class,
                () -> new KeyValueServiceImpl(List.of(configuration, configuration)));
        assertEquals("Duplicate key/value store configuration: default", error.getMessage());
    }

    @Test
    void reportsMissingDefaultWithoutPreventingExplicitStores() {
        var service = new KeyValueServiceImpl(
                List.of(new KeyValueStoreConfiguration("explicit", MemKeyValueStore::new)));
        try {
            assertTrue(service.getKeyValueStore("explicit") instanceof MemKeyValueStore);
            var error = assertThrows(IllegalStateException.class, () -> service.getKeyValueStore("missing"));
            assertEquals("Missing configuration for default key/value store", error.getMessage());
        } finally {
            service.close();
        }
    }

    @Test
    void closesProvidersExactlyOnceAndRejectsAccessAfterClose() {
        var unused = new AtomicInteger();
        var service = new KeyValueServiceImpl(List.of(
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
        var service = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", TrackingStore::new)));
        TrackingStore first = (TrackingStore) service.getKeyValueStore("first");
        TrackingStore second = (TrackingStore) service.getKeyValueStore("second");
        first.closeFailure = new IllegalStateException("first close failure");
        second.closeFailure = new IllegalStateException("second close failure");
        var error = assertThrows(IllegalStateException.class, service::close);
        boolean firstFailedFirst = error.getCause() == first.closeFailure;
        assertEquals("Failed to close key/value store: " + (firstFailedFirst ? "first" : "second"), error.getMessage());
        assertSame(firstFailedFirst ? first.closeFailure : second.closeFailure, error.getCause());
        assertEquals(List.of(firstFailedFirst ? second.closeFailure : first.closeFailure),
                List.of(error.getSuppressed()));
        assertEquals(0, first.closeFailure.getSuppressed().length);
        assertEquals(0, second.closeFailure.getSuppressed().length);
        assertTrue(service.getKeyValueStores().isEmpty());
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
        var service = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default",
                () -> attempts.getAndIncrement() == 0 ? failed : new TrackingStore())));
        try {
            var error = assertThrows(IllegalArgumentException.class, () -> service.getKeyValueStore("store"));
            assertSame(failed.initializeFailure, error);
            assertSame(failed.closeFailure, error.getSuppressed()[0]);
            assertEquals(1, failed.closeCount);
            assertNotSame(failed, service.getKeyValueStore("store"));
            assertEquals(2, attempts.get());
        } finally {
            service.close();
        }
    }

    @Test
    void initializationErrorClosesTheCandidateWithoutCachingIt() {
        var provider = mock(KeyValueStoreProvider.class);
        var failure = new AssertionError("initialization failed");
        var cleanupFailure = new IllegalStateException("close failed");
        doThrow(failure).when(provider).initialize(any());
        doThrow(cleanupFailure).when(provider).close();
        var service = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", () -> provider)));
        try {
            assertSame(failure, assertThrows(AssertionError.class, () -> service.getKeyValueStore("store")));
            assertEquals(List.of(cleanupFailure), List.of(failure.getSuppressed()));
            assertTrue(service.getKeyValueStores().isEmpty());
        } finally {
            service.close();
        }
        verify(provider).close();
    }

    @Test
    void preservesTransactionalCapabilityChecks() {
        var service = new KeyValueServiceImpl(List.of(
                new KeyValueStoreConfiguration("default", MemKeyValueStore::new, null, Map.of(), true)));
        try {
            assertThrows(UnsupportedOperationException.class, () -> service.getKeyValueStore("transactional"));
        } finally {
            service.close();
        }
    }

    @Test
    void createsOneProviderForConcurrentLookups() throws Exception {
        AtomicInteger created = new AtomicInteger();
        var service = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", () -> {
            created.incrementAndGet();
            return new MemKeyValueStore();
        })));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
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
        } finally {
            service.close();
        }
    }

    @Test
    void validatesDefinitionsAndFactoryResults() {
        assertThrows(IllegalArgumentException.class, () -> new KeyValueStoreConfiguration(" ", MemKeyValueStore::new));
        assertThrows(NullPointerException.class, () -> new KeyValueStoreConfiguration("default", null));
        var service = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", () -> null)));
        try {
            assertThrows(NullPointerException.class, () -> service.getKeyValueStore("store"));
        } finally {
            service.close();
        }
    }

    private static class TrackingStore extends MemKeyValueStore {

        KeyValueStoreProviderConfiguration descriptor;

        int closeCount;

        RuntimeException initializeFailure;

        RuntimeException closeFailure;

        @Override
        protected boolean supportsTransactions() {
            return true;
        }

        @Override
        public void initialize(KeyValueStoreProviderConfiguration descriptor) {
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
