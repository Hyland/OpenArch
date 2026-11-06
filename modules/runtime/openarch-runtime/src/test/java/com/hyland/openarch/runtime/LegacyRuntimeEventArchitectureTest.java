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
package com.hyland.openarch.runtime;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyRuntimeEventArchitectureTest {

    private static final Pattern FRAMEWORK_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.api\\.Framework;|Framework\\.)");

    @Test
    void trackerFrameworkAccessIsConfinedToLegacyEventAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/runtime/trackers");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(file -> {
                        try {
                            return FRAMEWORK_ACCESS.matcher(Files.readString(file)).find();
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertTrue(violations.isEmpty(), "Framework access in tracker classes: " + violations);
        }
    }
}
