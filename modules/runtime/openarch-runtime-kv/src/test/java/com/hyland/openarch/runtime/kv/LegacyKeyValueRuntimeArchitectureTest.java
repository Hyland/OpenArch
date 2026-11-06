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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyKeyValueRuntimeArchitectureTest {

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void componentRuntimeInheritanceIsConfinedToLegacyAdapter() throws Exception {
        try (var files = Files.walk(Path.of("src/main/java/com/hyland/openarch/runtime/kv"))) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(LegacyKeyValueRuntimeArchitectureTest::hasComponentRuntimeAccess)
                    .filter(path -> !path.endsWith("LegacyKeyValueServiceComponent.java"))
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void nativeAssemblyUsesPlainServiceImplementation() throws Exception {
        String configuration = Files.readString(
                Path.of("src/main/java/com/hyland/openarch/runtime/kv/config/KeyValueAutoConfiguration.java"));
        String service = Files.readString(
                Path.of("src/main/java/com/hyland/openarch/runtime/kv/DefaultKeyValueService.java"));
        assertThat(configuration).contains("new DefaultKeyValueService(stores)")
                .doesNotContain("KeyValueServiceImpl");
        assertThat(service).doesNotContain("DefaultComponent", "Framework.");
    }

    @Test
    void legacyXmlUsesTheNamedComponentAdapter() throws Exception {
        String descriptor = Files.readString(Path.of("src/main/resources/OSGI-INF/keyvalue-service.xml"));
        assertThat(descriptor).contains("LegacyKeyValueServiceComponent")
                .doesNotContain("KeyValueServiceImpl");
    }

    @Test
    void testResourcesDoNotDeclareLegacyComponentBundles() throws Exception {
        try (var files = Files.walk(Path.of("src/test/resources"))) {
            var violations = files.filter(path -> path.toString().endsWith(".xml")
                    || path.getFileName().toString().equals("MANIFEST.MF"))
                    .filter(path -> {
                        try {
                            String source = Files.readString(path);
                            return source.contains("<component") || source.contains("Repository-Component");
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    private static boolean hasComponentRuntimeAccess(Path file) {
        try {
            return COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
