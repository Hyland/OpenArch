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
package com.hyland.openarch.ecm.core.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import com.hyland.openarch.ecm.core.cache.CacheServiceImpl.AbstractCachePubSubInvalidator;
import com.hyland.openarch.ecm.core.cache.CacheServiceImpl.CacheInvalidation;
import com.hyland.openarch.runtime.pubsub.PubSubService;

import jakarta.inject.Inject;
import jakarta.inject.Named;

@SpringJUnitConfig({ NativeCacheTestConfiguration.class, TestCacheInvalidation.LocalCacheConfiguration.class })
@TestPropertySource(properties = { "repository.clustering.enabled=true", "repository.clustering.id=123" })
public class TestCacheInvalidation {

    protected static final String NODE2 = "456";

    private final List<CacheInvalidation> receivedInvalidations = new CopyOnWriteArrayList<>();

    public class DummyCachePubSubInvalidator extends AbstractCachePubSubInvalidator {

        DummyCachePubSubInvalidator(PubSubService service) {
            super(service);
        }

        @Override
        public CacheInvalidation deserialize(String message) throws IOException {
            return CacheInvalidation.deserialize(message);
        }

        @Override
        public void receivedMessage(CacheInvalidation invalidation) {
            receivedInvalidations.add(invalidation);
            super.receivedMessage(invalidation);
        }

        @Override
        protected Cache getCache(String name) {
            if (!name.equals(cache.getName())) {
                throw new UnsupportedOperationException(name);
            }
            return cache;
        }
    }

    @Inject
    @Named(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME)
    protected Cache cache;

    @Inject
    protected PubSubService pubSubService;

    @Inject
    protected CacheService cacheService;

    protected DummyCachePubSubInvalidator invalidator;

    @BeforeEach
    public void setUp() {
        CacheManagement local = (CacheManagement) cache;
        local.invalidateLocalAll();
        local.putLocal(NativeCacheTestConfiguration.KEY, NativeCacheTestConfiguration.VAL);
        invalidator = new DummyCachePubSubInvalidator(pubSubService);
        invalidator.initialize(CacheServiceImpl.CACHE_INVAL_PUBSUB_TOPIC, NODE2);
    }

    @AfterEach
    public void tearDown() {
        invalidator.close();
    }

    @Test
    public void testInvalidationsSent() {
        // write to the cache
        receivedInvalidations.clear();
        cache.put("key2", "val2");
        // no need to wait, everything is synchronous for in-memory pubsub

        // check invalidation
        assertEquals(1, receivedInvalidations.size());
        CacheInvalidation inval = receivedInvalidations.get(0);
        assertEquals(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME, inval.cacheName);
        assertEquals("key2", inval.key);

        // remove an entry from the cache
        receivedInvalidations.clear();
        cache.invalidate("key2");

        // check invalidation
        assertEquals(1, receivedInvalidations.size());
        inval = receivedInvalidations.get(0);
        assertEquals(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME, inval.cacheName);
        assertEquals("key2", inval.key);

        // invalidate all the keys
        receivedInvalidations.clear();
        cache.invalidateAll();

        // check invalidation for all keys
        assertEquals(1, receivedInvalidations.size());
        inval = receivedInvalidations.get(0);
        assertEquals(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME, inval.cacheName);
        assertEquals(AbstractCachePubSubInvalidator.ALL_KEYS, inval.key);
    }

    @Test
    public void testInvalidationsReceived() {
        // we have an entry in the cache
        assertEquals("val1", cache.get("key1"));

        // send an invalidation
        invalidator.sendInvalidation(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME, "key1");
        // no need to wait, everything is synchronous for in-memory pubsub

        // check the entry is gone
        assertNull(cache.get("key1"));
    }

    @Test
    public void testNoInvalidationsSentWhenClusterInvalidationDisabled() {
        Cache noInvalCache = cacheService.getCache("no-invalidation-test-cache");

        // write, invalidate and invalidateAll — none of these should produce a pub/sub message
        receivedInvalidations.clear();
        noInvalCache.put("key1", "val1");
        noInvalCache.invalidate("key1");
        noInvalCache.put("key2", "val2");
        noInvalCache.invalidateAll();

        assertTrue(receivedInvalidations.isEmpty(),
                "No invalidation messages should be sent for a cache with clusterInvalidation=false");
    }

    @Configuration(proxyBeanMethods = false)
    static class LocalCacheConfiguration {

        @Bean
        CacheConfiguration localCache() {
            return new CacheConfiguration("no-invalidation-test-cache", 1, Map.of(), false, InMemoryCacheImpl::new);
        }
    }
}
