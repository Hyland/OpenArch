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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ContextConfiguration;

/**
 * @since 9.1
 */
@ContextConfiguration(classes = TestMemKeyValueStore.Stores.class)
public class TestMemKeyValueStore extends AbstractKeyValueStoreTest {

    @Test
    public void testClass() {
        assertTrue(store instanceof MemKeyValueStore);
    }

    @Test
    public void testTransactionalStoreNotSupported() {
        assertSame(store, keyValueService.getKeyValueStore("default"));
        // this store implementation cannot take part in a transaction
        assertThrows(UnsupportedOperationException.class, () -> keyValueService.getKeyValueStore("transactional"));
    }

    @Override
    protected void sleepForTTLExpiration(long sleepMS) {
        try {
            Thread.sleep(sleepMS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Stores {
        @Bean
        KeyValueStoreConfiguration unsupportedTransactionalStore() {
            return new KeyValueStoreConfiguration("transactional", MemKeyValueStore::new, null, Map.of(), true);
        }
    }
}
