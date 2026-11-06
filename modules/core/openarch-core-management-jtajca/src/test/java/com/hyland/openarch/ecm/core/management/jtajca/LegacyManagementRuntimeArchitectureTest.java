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
package com.hyland.openarch.ecm.core.management.jtajca;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyManagementRuntimeArchitectureTest {

    private static final Pattern RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.(?:api\\.Framework|jtajca\\.RepositoryContainer);|"
                    + "Framework\\.|RepositoryContainer\\.|DefaultComponent|CoreInstance\\.)");

    @Test
    void runtimeComponentAndDirectAccessAreRetired() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core/management/jtajca");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                assertThat(RUNTIME_ACCESS.matcher(Files.readString(file)).find())
                        .as("Runtime access in %s", file).isFalse();
            }
        }
        assertThat(Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF")))
                .contains("Require-Bundle: com.hyland.openarch.ecm.core;visibility:=reexport");
        assertThat(Path.of("src/main/resources/OSGI-INF/default-monitor-component.xml")).doesNotExist();
    }

    @Test
    void nativeManagementContextsDoNotMockFramework() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/management/jtajca/NativeCoreManagementTest.java"));
        assertThat(source).doesNotContain("mockStatic(Framework.class)")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
    }
}
