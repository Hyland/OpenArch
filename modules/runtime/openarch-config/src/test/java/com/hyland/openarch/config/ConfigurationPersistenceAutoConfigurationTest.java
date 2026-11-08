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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;


import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;

class ConfigurationPersistenceAutoConfigurationTest {

    @Test
    void persistenceIsRegisteredAsABootAutoConfiguration() {
        var candidates = ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()).getCandidates();
        assertTrue(candidates.contains(ConfigurationPersistenceAutoConfiguration.class.getName()));
    }

    @Test
    void createsConfigurationPersistenceService() {
        var context = new AnnotationConfigApplicationContext();
        try (context) {
            context.register(ConfigurationPersistenceAutoConfiguration.class);
            context.refresh();
            assertNotNull(context.getBean(ConfigurationService.class));
            assertFalse(context.getBean(ConfigurationService.class) instanceof AutoCloseable);
        }
    }

    @Test
    void invokesTheDummyServicesAnnotatedLifecycle() {
        var configuration = mock(ConfigurationService.class);
        var dummy = new DummyServiceImpl(configuration);
        new ApplicationContextRunner().withBean(ConfigurationService.class, () -> configuration)
                                      .withBean(DummyServiceImpl.class, () -> dummy).run(context -> {
                                          verify(configuration).registerConfigurable(dummy);
                                          verify(configuration, never()).unregisterConfigurable(dummy);
                                          assertFalse(dummy instanceof AutoCloseable);
                                      });
        verify(configuration).unregisterConfigurable(dummy);
    }

    @Test
    void backsOffWhenTheApplicationProvidesAConfigurationService() {
        var context = new AnnotationConfigApplicationContext();
        var configurationService = mock(ConfigurationService.class);
        try (context) {
            context.registerBean(ConfigurationService.class, () -> configurationService);
            context.register(ConfigurationPersistenceAutoConfiguration.class);
            context.refresh();
            assertSame(configurationService, context.getBean(ConfigurationService.class));
            assertTrue(context.getBeansOfType(ConfigurationServiceImpl.class).isEmpty());
        }
    }

    @Test
    void suppliesOneSpringConfigurationPersistenceOwner() {
        var context = new AnnotationConfigApplicationContext();
        try (context) {
            context.register(ConfigurationPersistenceAutoConfiguration.class);
            context.refresh();
            assertNotNull(context.getBean(ConfigurationService.class));
            assertTrue(context.getBeansOfType(ConfigurationService.class).size() == 1);
        }
    }
}
