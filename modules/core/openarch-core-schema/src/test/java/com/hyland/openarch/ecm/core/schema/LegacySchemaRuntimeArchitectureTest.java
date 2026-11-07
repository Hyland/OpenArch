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
package com.hyland.openarch.ecm.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacySchemaRuntimeArchitectureTest {

    private static final Set<String> LEGACY_ADAPTERS = Set.of(
            "LegacySchemaRuntimeServices.java",
            "LegacyTypeServiceImpl.java");

    private static final Set<String> LEGACY_COMPONENTS = Set.of(
            "LegacyTypeServiceComponent.java");

    private static final Pattern FRAMEWORK_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.api\\.Framework;|"
                    + "Framework\\.|LegacySchemaRuntimeServices\\.)");

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void frameworkAccessIsConfinedToLegacyAdapters() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core/schema");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (FRAMEWORK_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Framework access in %s", file)
                            .isIn(LEGACY_ADAPTERS);
                }
                if (COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Component runtime access in %s", file)
                            .isIn(LEGACY_COMPONENTS);
                }
            }

        }
    }

    @Test
    void schemaXmlTargetsTheNamedTypeServiceComponent() throws Exception {
        var descriptor = Files.readString(Path.of("src/main/resources/OSGI-INF/SchemaService.xml"));
        assertThat(descriptor).contains("com.hyland.openarch.ecm.core.schema.LegacyTypeServiceComponent")
                .doesNotContain("com.hyland.openarch.ecm.core.schema.ObjectResolverService");
    }

    @Test
    void resolverXmlAndDescriptorsAreRetired() throws Exception {
        assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF/ObjectResolverService.xml"))).isTrue();
        assertThat(Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF")))
                .doesNotContain("ObjectResolverService.xml");
        assertThat(Files.notExists(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/schema/types/resolver/ObjectResolverDescriptor.java"))).isTrue();
    }
}
