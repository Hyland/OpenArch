/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;

@SpringJUnitConfig(NativeCacheTestConfiguration.class)
public class TestCacheInMemory {

    @Inject
    @Named(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME)
    protected Cache defaultCache;

    @Inject
    protected MetricRegistry metrics;

    @BeforeEach
    void seedCache() {
        CacheManagement cache = (CacheManagement) defaultCache;
        cache.invalidateLocalAll();
        cache.putLocal(NativeCacheTestConfiguration.KEY, NativeCacheTestConfiguration.VAL);
    }

    @Test
    public void getValue() throws IOException {
        String cachedVal = (String) defaultCache.get(NativeCacheTestConfiguration.KEY);
        assertTrue(defaultCache.hasEntry(NativeCacheTestConfiguration.KEY));
        assertEquals(NativeCacheTestConfiguration.VAL, cachedVal);
    }

    @Test
    public void computeIfAbsent() {
        assertNull(defaultCache.get("key2"));
        assertEquals("val2", defaultCache.computeIfAbsent("key2", () -> "val2"));
        assertEquals("val2", defaultCache.get("key2"));
    }

    @Test
    public void keySet() {
        assertNotNull(defaultCache.get(NativeCacheTestConfiguration.KEY));
        defaultCache.put("key2", "val2");
        Set<String> keys = defaultCache.keySet();
        assertTrue(keys.contains("key2"));
    }

    @Test
    public void keyNotExist() throws IOException {
        assertNull(defaultCache.get("key-not-exist"));
        assertFalse(defaultCache.hasEntry("key-not-exist"));
    }

    @Test
    public void putUpdateGet() throws IOException {
        String val2 = "val2";
        defaultCache.put(NativeCacheTestConfiguration.KEY, val2);
        val2 = (String) defaultCache.get(NativeCacheTestConfiguration.KEY);
        assertEquals("val2", val2);
    }

    @Test
    public void putNullKey() throws IOException {
        try {
            defaultCache.put(null, "val-null");
            fail("Should raise exception !");
        } catch (Exception e) {
            assertEquals("Can't put a null key for the cache 'default-test-cache'!", e.getMessage());
        }
    }

    @Test
    @Disabled
    public void ttlExpire() throws InterruptedException, IOException {
        // Default config test set the TTL to 1mn, so wait 1mn and 1s
        Thread.sleep(61000);
        String expiredVal = (String) defaultCache.get(NativeCacheTestConfiguration.KEY);
        assertNull(expiredVal);
    }

    @Test
    public void invalidateKey() throws IOException {
        assertNotNull(defaultCache.get(NativeCacheTestConfiguration.KEY));
        defaultCache.invalidate(NativeCacheTestConfiguration.KEY);
        assertNull(defaultCache.get(NativeCacheTestConfiguration.KEY));
    }

    @Test
    public void invalidateAll() {
        assertNotNull(defaultCache.get(NativeCacheTestConfiguration.KEY));
        defaultCache.put("key2", "val2");
        assertNotNull(defaultCache.get("key2"));
        defaultCache.invalidateAll();
        assertNull(defaultCache.get(NativeCacheTestConfiguration.KEY));
        assertNull(defaultCache.get("key2"));
    }

    @Test
    public void hasMetrics() {
        List<MetricName> expected = Stream.of("nuxeo.cache.read", "nuxeo.cache.hit", "nuxeo.cache.hit.ratio",
                "nuxeo.cache.invalidation", "nuxeo.cache.size")
                                          .map(name -> MetricName.build(name).tagged("cache", "default-test-cache"))
                                          .toList();
        assertTrue(metrics.getNames().containsAll(expected));
    }
}
