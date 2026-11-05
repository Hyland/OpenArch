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
package com.hyland.openarch.rest;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class LegacyRestDocumentRuntimeArchitectureTest {

    @Test
    void frameworkAndCoreInstanceAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith("LegacyRestDocumentRuntimeServices.java"))
                    .filter(path -> {
                        try {
                            String source = Files.readString(path);
                            return source.contains("Framework.") || source.contains("CoreInstance.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void sharedMetricRegistryAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith("LegacyRestDocumentRuntimeServices.java"))
                    .filter(path -> {
                        try {
                            return Files.readString(path).contains("SharedMetricRegistries.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void defaultUploadHandlerDoesNotResolveServicesFromTheLegacyRuntime() throws Exception {
        var source = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/rest/upload/handler/DefaultUploadHandler.java"));
        assertThat(source).doesNotContain("LegacyRestDocumentRuntimeServices");
    }

    @Test
    void externalUriPolicyUsesInjectedProperties() throws Exception {
        var source = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/rest/upload/UploadExternalUriClient.java"));
        assertThat(source).doesNotContain("LegacyRestDocumentRuntimeServices");
    }
}
