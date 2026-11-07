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
package com.hyland.openarch.runtime.springboot;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;

class LegacyBridgeArchitectureTest {

    private static final Set<String> FRAMEWORK_ADAPTERS = Set.of();

    private static final Set<String> OSGI_ADAPTERS = Set.of();

    private static final Set<String> METRICS_ADAPTERS = Set.of();

    @Test
    void frameworkAccessIsConfinedToLegacyBridgeAdapters() throws IOException {
        assertAccessConfinedTo(FRAMEWORK_ADAPTERS, "Framework\\.", "CoreInstance\\.");
    }

    @Test
    void osgiTypesAreConfinedToLegacyBootstrapAdapters() throws IOException {
        assertAccessConfinedTo(OSGI_ADAPTERS, "org\\.osgi\\.", "com\\.hyland\\.openarch\\.osgi\\.", "OSGiRuntimeService");
    }

    @Test
    void sharedMetricRegistryAccessIsRetired() throws IOException {
        assertThat(Path.of(
                "src/main/java/com/hyland/openarch/runtime/springboot/config/LegacyMetricsRuntimeServices.java"))
                .doesNotExist();
        assertAccessConfinedTo(METRICS_ADAPTERS, "import\\s+io\\.dropwizard\\.metrics5\\.SharedMetricRegistries;",
                "SharedMetricRegistries\\.getOrCreate");
    }

    @Test
    void nativeRuntimeModeTestDoesNotMockFramework() throws IOException {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/runtime/springboot/config/NativeRuntimeModeTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
    }

    @Test
    void springBootBridgeDoesNotPublishOsgiBundleMetadata() {
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
    }

    @Test
    void applicationBootstrapAndItsXmlFixturesAreRetired() {
        for (var source : Set.of("OpenArchApplication.java", "application/loader/SpringBootFrameworkLoader.java",
                "osgi/SpringBootNestedJarBundleFile.java",
                "config/OpenArchApplicationConfiguration.java", "actuator/OpenArchApplicationHealthIndicator.java")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/runtime/springboot", source)).doesNotExist();
        }
        assertThat(Path.of("src/test/resources/OSGI-INF/test-component.xml")).doesNotExist();
        assertThat(Path.of("src/test/resources/META-INF/MANIFEST.MF")).doesNotExist();
    }

    private static void assertAccessConfinedTo(Set<String> allowedFiles, String... patterns) throws IOException {
        try (var files = Files.walk(Path.of("src/main/java"))) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            return containsAny(Files.readString(path), patterns);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .filter(path -> !allowedFiles.contains(path.getFileName().toString()))
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    private static boolean containsAny(String source, String... patterns) {
        for (String pattern : patterns) {
            if (source.matches("(?s).*" + pattern + ".*")) {
                return true;
            }
        }
        return false;
    }
}
