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
package com.hyland.openarch.opensearch;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class NativeSearchFixtureArchitectureTest {

    @Test
    void searchFixturesDoNotReintroduceLegacyBootstrap() throws Exception {
        var root = Path.of("src/test");
        assertThat(root).isDirectory();
        var legacyImport = Pattern.compile(
                "(?m)^import\\s+(?:static\\s+)?(?:com\\.hyland\\.openarch\\.runtime\\."
                        + "(?:test\\.|springboot\\.junit\\.)|com\\.google\\.inject\\.)");
        try (var files = Files.walk(root)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                if (file.toString().endsWith(".java")) {
                    assertThat(legacyImport.matcher(Files.readString(file)).find())
                            .as("Legacy testing import in %s", file).isFalse();
                } else if (file.toString().endsWith(".xml")) {
                    assertThat(Files.readString(file)).as("Legacy component XML in %s", file)
                            .doesNotContain("<component");
                }
            }
        }
        assertThat(root.resolve("resources/META-INF/MANIFEST.MF")).doesNotExist();
    }

    @Test
    void nativeSearchTestsDoNotMockFramework() throws Exception {
        var indexing = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/opensearch/NativeSearchIndexingTest.java"));
        assertThat(indexing).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
        var transport = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/opensearch/client/NativeOpenSearchTransportTest.java"));
        assertThat(transport).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
        var propagation = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/opensearch/test/TestDisableAutoIndexingEventPropagation.java"));
        assertThat(propagation).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
    }
}
