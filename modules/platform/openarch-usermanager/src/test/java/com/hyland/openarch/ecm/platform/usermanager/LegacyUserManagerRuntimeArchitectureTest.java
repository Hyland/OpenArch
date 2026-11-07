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
package com.hyland.openarch.ecm.platform.usermanager;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyUserManagerRuntimeArchitectureTest {

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void frameworkAccessIsRetired() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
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
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/platform/usermanager/LegacyUserManagerRuntimeServices.java"))
                .doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/platform/usermanager/RepositoryPrincipalImpl.java")))
                .doesNotContain("readResolve()", "LegacyUserManagerRuntimeServices");
    }

    @Test
    void componentRuntimeInheritanceIsRetired() throws Exception {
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
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void userServiceXmlAndReflectiveConfigurationRegistryAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/UserService.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        for (String source : java.util.List.of("LegacyUserServiceComponent.java", "UserManagerRegistry.java",
                "UserManagerDescriptor.java", "ConfigInjector.java")) {
            assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/platform/usermanager").resolve(source))
                    .doesNotExist();
        }
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/platform/usermanager/UserManagerResolver.java")))
                .doesNotContain("LegacyUserManagerRuntimeServices", "public UserManagerResolver()");
    }

    @Test
    void nativeResolverContextsHideFrameworkInsteadOfMockingIt() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/platform/usermanager/NativeUserManagerResolverTest.java"));
        assertThat(source).doesNotContain("mockStatic(Framework.class)", "Framework.getService")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
    }
}
