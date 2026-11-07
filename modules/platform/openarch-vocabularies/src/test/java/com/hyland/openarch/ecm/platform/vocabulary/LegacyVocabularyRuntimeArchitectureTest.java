/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/) and others.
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;

class LegacyVocabularyRuntimeArchitectureTest {

    @Test
    void resolverFactoriesAndServiceAreDiscoveredInBothRuntimeModes() throws Exception {
        var imports = Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"));
        assertTrue(imports.contains(VocabularyAutoConfiguration.class.getName()));

        try (var nativeContext = new AnnotationConfigApplicationContext(VocabularyAutoConfiguration.class)) {
            assertTrue(nativeContext.containsBean("vocabularyService"));
        }

        try (var legacyContext = new AnnotationConfigApplicationContext()) {
            legacyContext.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("openarch.runtime.mode", "legacy")));
            legacyContext.register(VocabularyAutoConfiguration.class);
            legacyContext.refresh();
            assertTrue(legacyContext.containsBean("vocabularyService"));
            assertTrue(legacyContext.containsBean("vocabularyResolver"));
        }
    }

    @Test
    void runtimeAndGlobalSpringContextAcquisitionIsRetired() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        assertFalse(Files.exists(sourceRoot.resolve(
                "com/hyland/openarch/ecm/platform/vocabulary/LegacyVocabularyRuntimeServices.java")));
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            String source = Files.readString(path);
                            return source.contains("Framework.") || source.contains("CoreInstance.")
                                    || source.contains("ApplicationContextHelper.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertTrue(violations.isEmpty(), () -> "Unexpected runtime references: " + violations);
        }
    }
}
