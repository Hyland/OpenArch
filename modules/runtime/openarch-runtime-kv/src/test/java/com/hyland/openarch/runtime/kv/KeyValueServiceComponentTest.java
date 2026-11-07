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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;

class KeyValueServiceComponentTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class));

    @Test
    void rebuildsStoresAfterContextRestart() {
        var previous = new AtomicReference<KeyValueStore>();
        runner.run(context -> {
            var store = context.getBean(KeyValueService.class).getKeyValueStore("store");
            store.put("key", "value");
            previous.set(store);
        });
        runner.run(context -> {
            var current = context.getBean(KeyValueService.class).getKeyValueStore("store");
            assertNotSame(previous.get(), current);
            assertNull(current.getString("key"));
        });
    }

    @Test
    void readsContextLocalDefinitions() {
        transactionalRunner().run(context -> assertThrows(UnsupportedOperationException.class,
                () -> context.getBean(KeyValueService.class).getKeyValueStore("transactional")));
    }

    @Test
    void doesNotRetainOtherContextsDefinitions() {
        transactionalRunner().run(context -> assertThrows(UnsupportedOperationException.class,
                () -> context.getBean(KeyValueService.class).getKeyValueStore("transactional")));
        runner.run(context -> {
            var store = context.getBean(KeyValueService.class).getKeyValueStore("transactional");
            store.put("key", "value");
            assertEquals("value", store.getString("key"));
        });
    }

    @Test
    void legacyConsumersShareTheSpringOwnerAndItsContextLifecycle() {
        var owner = new AtomicReference<KeyValueService>();
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            var service = context.getBean(KeyValueService.class);
            owner.set(service);
            assertEquals(service, context.getBean(LegacyServiceBinding.class).resolve());
            var store = service.getKeyValueStore("default");
            store.put("legacy", "value");
            assertEquals("value", store.getString("legacy"));
        });
        assertThrows(IllegalStateException.class, () -> owner.get().getKeyValueStore("default"));
    }

    private ApplicationContextRunner transactionalRunner() {
        return runner.withBean(KeyValueStoreConfiguration.class,
                () -> new KeyValueStoreConfiguration("transactional", MemKeyValueStore::new, null, Map.of(), true));
    }

}
