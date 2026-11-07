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
package com.hyland.openarch.ecm.core.storage.mongodb;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyMongoDBRepositoryRuntimeArchitectureTest {

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void componentRuntimeInheritanceAndGlobalAcquisitionAreRetired() throws Exception {
        try (var files = Files.walk(Path.of("src/main/java/com/hyland/openarch/ecm/core/storage/mongodb"))) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                assertThat(COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find())
                        .as("Component runtime access in %s", file).isFalse();
                assertThat(Files.readString(file)).doesNotContain("com.hyland.openarch.runtime.api.Framework",
                        "Framework.", "CoreInstance.", "LegacyMongoDBRuntimeServices");
            }
        }
    }

    @Test
    void repositoryXmlAndManifestAreRetired() {
        assertThat(Path.of("src/main/resources/OSGI-INF/mongodb-repository-service.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/mongodb-repository-config.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/storage/mongodb/MongoDBRepositoryFactory.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/storage/mongodb/LegacyMongoDBRuntimeServices.java"))
                .doesNotExist();
    }

    @Test
    void nativeFulltextConfigurationTestDoesNotUseFrameworkDirectly() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/storage/mongodb/NativeFulltextBlobProviderConfigurationTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework",
                "mockStatic(Framework.class)", "Framework.getService");
    }
}
