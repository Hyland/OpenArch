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
package com.hyland.openarch.runtime.cluster;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyClusterApiRuntimeArchitectureTest {

    private static final Set<String> LEGACY_COMPONENTS = Set.of("LegacyBasicClusterServiceComponent.java");

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void frameworkAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith("LegacyClusterApiRuntimeServices.java"))
                    .filter(path -> {
                        try {
                            return Files.readString(path).contains("Framework.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void idempotencySingletonAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith("LegacyClusterApiRuntimeServices.java"))
                    .filter(path -> {
                        try {
                            return Files.readString(path).contains("IdempotencyHandler.instance()");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void componentRuntimeInheritanceIsConfinedToLegacyComponent() throws Exception {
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
                    .filter(path -> !LEGACY_COMPONENTS.contains(path.getFileName().toString()))
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void legacyClusterDescriptorUsesTheNamedLifecycleAdapter() throws Exception {
        var descriptor = Files.readString(Path.of("src/main/resources/OSGI-INF/cluster-service.xml"));
        assertThat(descriptor).contains("LegacyBasicClusterServiceComponent")
                .doesNotContain("implementation class=\"com.hyland.openarch.runtime.cluster.BasicClusterServiceComponent\"");
    }

    @Test
    void nativeClusterServiceIsDiscoverableThroughSpringBoot() throws Exception {
        var imports = Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"));
        assertThat(imports).contains("com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration");
    }
}
