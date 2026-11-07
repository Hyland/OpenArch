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
package com.hyland.openarch.ecm.core.transientstore;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class NativeTransientStoreArchitectureTest {

    @Test
    void runtimeLookupsAndXmlRegistrationAreRetired() throws Exception {
        try (var files = Files.walk(Path.of("src/main/java/com/hyland/openarch/ecm/core/transientstore"))) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                assertThat(Files.readString(file)).as("Runtime lookup in %s", file).doesNotContain("Framework");
            }
        }
        assertThat(Path.of("src/main/resources/OSGI-INF/transientstore-config.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/transientstore-service.xml")).doesNotExist();
        assertThat(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/transientstore/keyvalueblob/LegacyKeyValueBlobTransientStore.java"))
                        .doesNotExist();
        var schedules = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/transientstore/config/TransientStoreTasksAutoConfiguration.java"));
        assertThat(schedules).doesNotContain("LegacyTransientStorageGCScheduledJob", "LegacyTransientStorageGCTaskProcessor")
                .contains("new ScheduleDefinition", "new TaskProcessorConfiguration");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/transientstore/TransientStorageComponent.java")))
                        .doesNotContain("legacyDescriptor", "legacyWarning", "configurations == null");
    }

    @Test
    void nativeTaskTestsHideFrameworkInsteadOfMockingIt() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/transientstore/TransientStoreTasksAutoConfigurationTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
    }
}
