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
package com.hyland.openarch.config;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.mockito.Mockito.mock;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;

class ConfigurationPersistenceAutoConfigurationTest {

    @Test
    void nativePersistenceIsRegisteredAsABootAutoConfiguration() {
        var candidates = ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()).getCandidates();
        assertTrue(candidates.contains(ConfigurationPersistenceAutoConfiguration.class.getName()));
    }

    @Test
    void nativeConfigurationPersistenceDoesNotRequireTheRuntimeApiPackage() {
        var context = new AnnotationConfigApplicationContext();
        try (context) {
            context.setClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"));
            context.register(ConfigurationPersistenceAutoConfiguration.class);
            context.refresh();
            assertNotNull(context.getBean(ConfigurationService.class));
        }
    }

    @Test
    void backsOffWhenTheApplicationProvidesAConfigurationService() {
        var context = new AnnotationConfigApplicationContext();
        var configurationService = mock(ConfigurationService.class);
        try (context) {
            context.setClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"));
            context.registerBean(ConfigurationService.class, () -> configurationService);
            context.register(ConfigurationPersistenceAutoConfiguration.class);
            context.refresh();
            assertSame(configurationService, context.getBean(ConfigurationService.class));
            assertTrue(context.getBeansOfType(ConfigurationServiceImpl.class).isEmpty());
        }
    }

    @Test
    void bindsSpringConfigurationPersistenceInLegacyMode() {
        var context = new AnnotationConfigApplicationContext();
        try (context) {
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("openarch.runtime.mode", "legacy")));
            context.register(ConfigurationPersistenceAutoConfiguration.class);
            context.refresh();
            assertNotNull(context.getBean(ConfigurationService.class));
            assertSame(context.getBean(ConfigurationService.class), context.getBean(LegacyServiceBinding.class).resolve());
        }
    }
}
