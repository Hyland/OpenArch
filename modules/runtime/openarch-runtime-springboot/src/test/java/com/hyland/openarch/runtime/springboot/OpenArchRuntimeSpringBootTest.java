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
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

@SpringJUnitConfig(OpenArchRuntimeSpringBootTest.ReceivingConfiguration.class)
@TestPropertySource(locations = "classpath:application.properties")
public class OpenArchRuntimeSpringBootTest {

    private static final String PREVIOUS_PROPERTY = System.getProperty("component.property.value");

    @Autowired
    KeyValueService keyValueService;

    @Autowired
    ConfiguredOwners owners;

    @Test
    public void typedSpringFixtureReceivesItsOwnersAndResolvedPropertiesWithoutGlobalPublication() {
        assertSame(keyValueService, owners.keyValues());
        assertEquals("Set by application.properties", owners.value());
        assertEquals("Set by application.properties Reference", owners.reference());
        assertEquals("Set by application.properties Reference", owners.derivedReference());
        assertEquals(System.getProperty("java.specification.version"), owners.systemValue());
        assertEquals(PREVIOUS_PROPERTY, System.getProperty("component.property.value"));
    }

    record ConfiguredOwners(KeyValueService keyValues, String value, String reference, String derivedReference,
            String systemValue) {
    }

    @Configuration(proxyBeanMethods = false)
    @Import(KeyValueAutoConfiguration.class)
    static class ReceivingConfiguration {

        @Bean
        @ConditionalOnProperty(name = "mock.component.enabled", havingValue = "true")
        ConfiguredOwners configuredOwners(KeyValueService keyValues,
                @Value("${component.property.value:Default Prop value}") String value,
                @Value("${component.property.reference.value}") String reference,
                @Value("${component.property.value} Reference") String derivedReference,
                @Value("${java.specification.version}") String systemValue) {
            return new ConfiguredOwners(keyValues, value, reference, derivedReference, systemValue);
        }
    }
}
