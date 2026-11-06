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

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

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
    void legacyComponentDelegatesStoreLifecycleToThePlainService() throws Exception {
        var descriptor = new KeyValueStoreDescriptor();
        descriptor.name = DefaultKeyValueService.DEFAULT_STORE_ID;
        descriptor.klass = MemKeyValueStore.class;
        var component = new TestLegacyComponent(List.of(descriptor));

        assertEquals(LegacyKeyValueServiceComponent.APPLICATION_STARTED_ORDER, component.getApplicationStartedOrder());
        assertThrows(IllegalStateException.class, () -> component.getKeyValueStore("default"));
        component.start();
        var store = component.getKeyValueStore("default");
        store.put("legacy", "value");
        assertEquals("value", store.getString("legacy"));
        component.stop();
        assertThrows(IllegalStateException.class, () -> component.getKeyValueStore("default"));
        component.start();
        assertNull(component.getKeyValueStore("default").getString("legacy"));
        component.stop();
    }

    private ApplicationContextRunner transactionalRunner() {
        return runner.withBean(KeyValueStoreConfiguration.class,
                () -> new KeyValueStoreConfiguration("transactional", MemKeyValueStore::new, null, Map.of(), true));
    }

    private static class TestLegacyComponent extends LegacyKeyValueServiceComponent {

        private final List<KeyValueStoreDescriptor> descriptors;

        TestLegacyComponent(List<KeyValueStoreDescriptor> descriptors) {
            this.descriptors = descriptors;
        }

        @Override
        protected <T> List<T> getRegistryContributions(String point) {
            assertEquals(XP_CONFIG, point);
            @SuppressWarnings("unchecked")
            List<T> result = (List<T>) (List<?>) descriptors;
            return result;
        }
    }
}
