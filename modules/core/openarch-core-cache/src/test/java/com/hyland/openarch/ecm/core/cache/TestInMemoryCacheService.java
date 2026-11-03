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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;

import jakarta.inject.Inject;
import jakarta.inject.Named;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * @author Maxime Hilaire
 */
@SpringJUnitConfig(NativeCacheTestConfiguration.class)
public class TestInMemoryCacheService {

    @Inject
    @Named(NativeCacheTestConfiguration.DEFAULT_TEST_CACHE_NAME)
    Cache defaultCache;

    @Inject
    @Named(NativeCacheTestConfiguration.MAXSIZE_TEST_CACHE_NAME)
    Cache maxSizeCache;

    @BeforeEach
    void seedCache() {
        CacheManagement cache = (CacheManagement) defaultCache;
        cache.invalidateLocalAll();
        cache.putLocal(NativeCacheTestConfiguration.KEY, NativeCacheTestConfiguration.VAL);
    }

    @Test
    public void getGuavaCache() {
        Cache backend = defaultCache;
        while (backend instanceof CacheWrapper wrapper) {
            backend = wrapper.cache;
        }
        assertInstanceOf(InMemoryCacheImpl.class, backend);
    }

    @Test
    public void maxSizeZero() throws IOException {
        maxSizeCache.put("key", "val");
        assertNull(maxSizeCache.get("key"));
    }

    @Test
    public void maxSizeExceeded() throws IOException {
        // Default test config set to 3 the maxSize, and the cache already
        // contains the key1
        defaultCache.put("key2", "val2");
        defaultCache.put("key3", "val3");

        // Value inserted afterwards will remove the first inserted (size-based
        // eviction system)
        defaultCache.put("key4", "val4");
        defaultCache.put("key5", "val5");

        // Check that new values have been stored
        assertNotNull(defaultCache.get("key4"));
        assertNotNull(defaultCache.get("key5"));

        // Check that the oldest values have been evicted
        assertNull(defaultCache.get("key1"));
        assertNull(defaultCache.get("key2"));
    }

}
