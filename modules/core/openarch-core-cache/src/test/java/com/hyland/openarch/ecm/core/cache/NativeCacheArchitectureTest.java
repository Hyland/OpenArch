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
package com.hyland.openarch.ecm.core.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class NativeCacheArchitectureTest {

    private static final Set<String> LEGACY_ADAPTERS = Set.of(
            "LegacyTransientStorageComponent.java",
            "LegacyTransientStorageGCScheduledJob.java",
            "LegacyTransientStorageGCTaskProcessor.java",
            "LegacyKeyValueBlobTransientStore.java");

    private static final Set<String> LEGACY_COMPONENTS = Set.of(
            "LegacyTransientStoreServiceComponent.java");

    private static final Pattern FRAMEWORK_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.api\\.Framework;|"
                    + "import\\s+io\\.dropwizard\\.metrics5\\.SharedMetricRegistries;|"
                    + "Framework\\.|SharedMetricRegistries\\.)");

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void frameworkAccessIsConfinedToLegacyCacheAdapters() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (FRAMEWORK_ACCESS.matcher(Files.readString(file)).find()) {
                    var name = file.getFileName().toString();
                    assertThat(LEGACY_ADAPTERS).as("Framework access in %s", file).contains(name);
                }
                if (COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    var name = file.getFileName().toString();
                    assertThat(LEGACY_COMPONENTS).as("Component runtime access in %s", file).contains(name);
                }

            }
        }
    }

    @Test
    void cacheXmlAndSharedRegistryFallbacksAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/CacheService.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/OSGI-INF/cache-config.xml")).doesNotExist();
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/cache/CacheServiceImpl.java")))
                .doesNotContain("MapRegistry", "legacyRegistry", "LegacyCacheRuntimeServices");
        assertThat(Files.readString(Path.of("src/main/java/com/hyland/openarch/ecm/core/cache/CacheMetrics.java")))
                .doesNotContain("LegacyCacheRuntimeServices", "SharedMetricRegistries",
                        "CacheMetrics(CacheManagement cache)");
    }
}
