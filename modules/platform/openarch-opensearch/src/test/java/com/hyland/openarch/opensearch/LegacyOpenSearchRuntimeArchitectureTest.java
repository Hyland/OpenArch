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
package com.hyland.openarch.opensearch;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyOpenSearchRuntimeArchitectureTest {

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void frameworkAndCoreInstanceAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith("LegacyOpenSearchRuntimeServices.java"))
                    .filter(path -> {
                        try {
                            String source = Files.readString(path);
                            return source.contains("Framework.") || source.contains("CoreInstance.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void sharedMetricRegistryAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith("LegacyOpenSearchRuntimeServices.java"))
                    .filter(path -> {
                        try {
                            return Files.readString(path).contains("SharedMetricRegistries.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void componentRuntimeInheritanceIsConfinedToLegacyOpenSearchComponent() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            return COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(path)).find();
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .filter(path -> !path.endsWith("LegacyOpenSearchServiceComponent.java"))
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void serviceXmlTargetsTheNamedLegacyComponent() throws Exception {
        var descriptor = Files.readString(Path.of("src/main/resources/OSGI-INF/opensearch-service.xml"));
        assertThat(descriptor).contains("com.hyland.openarch.opensearch.LegacyOpenSearchServiceComponent");
    }

    @Test
    void indexingListenerXmlIsRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/listener-contrib.xml")).doesNotExist();
        assertThat(Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF")))
                .doesNotContain("listener-contrib.xml");
    }

    @Test
    void indexingScrollerXmlIsRetiredInFavorOfItsTypedCompatibilityConstructor() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/async-tasks-contrib.xml")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/opensearch/NativeSearchIndexingAutoConfiguration.java")))
                .contains("new LegacyIndexingScrollerTaskProcessor()");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/opensearch/tasks/IndexingScrollerTaskProcessor.java")))
                .doesNotContain("public IndexingScrollerTaskProcessor()", "LegacyAsyncTasksRuntimeServices");
    }
}
