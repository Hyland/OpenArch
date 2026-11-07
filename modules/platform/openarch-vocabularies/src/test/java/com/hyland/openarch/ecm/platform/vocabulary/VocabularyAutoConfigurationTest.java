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
package com.hyland.openarch.ecm.platform.vocabulary;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;

class VocabularyAutoConfigurationTest {

    @Test
    void resolverFactoriesAndServiceAreDiscoveredBySpring() {
        try (var context = discoveredAutoConfigurationContext(VocabularyAutoConfiguration.class.getName())) {
            assertTrue(context.containsBean("vocabularyService"));
            assertTrue(context.containsBean("vocabularyResolver"));
        }
    }

    private static AnnotationConfigApplicationContext discoveredAutoConfigurationContext(String... included) {
        var exclusions = ImportCandidates.load(AutoConfiguration.class,
                Thread.currentThread().getContextClassLoader()).getCandidates().stream()
                .filter(candidate -> !List.of(included).contains(candidate)).collect(Collectors.joining(","));
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("auto-configuration-test",
                Map.of("spring.autoconfigure.exclude", exclusions)));
        context.register(AutoConfigurationDiscovery.class);
        context.refresh();
        return context;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigurationDiscovery {
    }
}
