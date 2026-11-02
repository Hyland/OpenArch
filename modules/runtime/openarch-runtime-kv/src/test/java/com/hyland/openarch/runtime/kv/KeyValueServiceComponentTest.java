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

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.test.runner.Deploy;
import com.hyland.openarch.runtime.test.runner.Features;
import com.hyland.openarch.runtime.test.runner.FeaturesExtension;
import com.hyland.openarch.runtime.test.runner.RuntimeFeature;

@ExtendWith(FeaturesExtension.class)
@Features(RuntimeFeature.class)
@Deploy("com.hyland.openarch.runtime.kv")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class KeyValueServiceComponentTest {

    @Inject
    KeyValueService service;

    @Test
    void rebuildsStoresAfterComponentRestart() {
        KeyValueStore previous = service.getKeyValueStore("store");
        previous.put("key", "value");
        Framework.getRuntime().getComponentManager().restart(false);
        KeyValueStore current = Framework.getService(KeyValueService.class).getKeyValueStore("store");
        assertNotSame(previous, current);
        assertNull(current.getString("key"));
    }

    @Test
    @Order(1)
    @Deploy("com.hyland.openarch.runtime.kv.tests:OSGI-INF/test-keyvalueservice-transactional.xml")
    void readsMethodLevelContributions() {
        assertThrows(UnsupportedOperationException.class, () -> service.getKeyValueStore("transactional"));
    }

    @Test
    @Order(2)
    void doesNotRetainOtherMethodsContributions() {
        KeyValueStore store = service.getKeyValueStore("transactional");
        store.put("key", "value");
        assertEquals("value", store.getString("key"));
    }
}
