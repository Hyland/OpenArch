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
package com.hyland.openarch.ecm.platform.login;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class NativeLoginArchitectureTest {

    @Test
    void loginModuleHasNoComponentOrFrameworkAcquisition() throws IOException {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            String source = Files.readString(path);
                            return source.contains("DefaultComponent") || source.contains("Framework.")
                                    || source.contains("getExtensionPointRegistry(");
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void nativeLoginConfigurationDoesNotDependOnLegacyRuntimeServices() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/platform/login/config/NativeLoginAutoConfiguration.java"));
        assertThat(source).doesNotContain("Framework", "DefaultComponent", "LegacyUserManagerRuntimeServices",
                "getService(");
    }

    @Test
    void loginContributionsAndPrincipalFactoryFallbacksAreRetired() throws IOException {
        assertThat(Path.of("src/main/resources/OSGI-INF/login-as-contrib.xml")).doesNotExist();
        assertThat(Path.of("src/main/resources/META-INF/MANIFEST.MF")).doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/platform/login/UserManagerPrincipalFactory.java")))
                .doesNotContain("LegacyUserManagerRuntimeServices", "userManager == null", "systemLogin == null",
                        "UserManagerPrincipalFactory()");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/platform/login/LegacyUserManagerPrincipalFactory.java")))
                .doesNotContain("LegacyUserManagerRuntimeServices", "LegacyUserManagerPrincipalFactory()");
    }
}
