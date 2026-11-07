/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.runtime.springboot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.model.ComponentManager;
import com.hyland.openarch.runtime.springboot.config.OpenArchApplicationConfiguration;
import com.hyland.openarch.runtime.springboot.application.loader.SpringBootFrameworkLoader;
import com.hyland.openarch.runtime.springboot.mock.IMockComponent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest(classes = { OpenArchApplicationConfiguration.class })
@ImportAutoConfiguration(KeyValueAutoConfiguration.class)
@TestPropertySource(locations = { "classpath:application.properties" }, properties = "openarch.runtime.mode=legacy")
public class OpenArchRuntimeSpringBootTest {

    @BeforeAll
    static void stopPreviousBootstrap() throws Exception {
        SpringBootFrameworkLoader.stop();
    }

    @Autowired
    KeyValueService keyValueService;

    @Test
    public void testMockComponent() {
        ComponentManager cm = Framework.getRuntime().getComponentManager();
        assertNotNull(cm);
        assertNotNull(cm.getComponent("com.hyland.openarch.runtime.springboot.MockComponent"));
        IMockComponent comp = Framework.getService(IMockComponent.class);
        assertNotNull(comp);
        assertSame(keyValueService, comp.getKeyValueServiceAtActivation());
        assertSame(keyValueService, Framework.getService(KeyValueService.class));
        assertEquals("Set by application.properties", comp.getPropertyValue());
        assertEquals("Set by application.properties Reference", comp.getReferencePropertyValue());
        assertEquals("Set by application.properties Reference", comp.getReferenceProperty2Value());
        // check that sys source prop references are still resolved
        assertEquals(System.getProperty("java.specification.version"), comp.getSysPropertyValue());
    }

}
