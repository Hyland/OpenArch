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
package com.hyland.openarch.async.tasks;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyAsyncTasksRuntimeArchitectureTest {

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void scrollerEngineDoesNotSelectRuntimeCollaborators() throws Exception {
        var source = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/async/tasks/scroller/AbstractScrollerTaskProcessor.java"));
        assertTrue(!source.contains("LegacyAsyncTasksRuntimeServices") && !source.contains("services == null")
                && !source.contains("protected AbstractScrollerTaskProcessor()"));
        var configuration = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/async/tasks/config/DefaultTaskProcessorsAutoConfiguration.java"));
        assertTrue(!configuration.contains("LegacyBatchingScrollerTaskProcessor")
                && !configuration.contains("LegacyAsyncTasksRuntimeServices"));
        for (var retired : java.util.List.of("scroller/LegacyBatchingScrollerTaskProcessor.java",
                "executors/LegacySetPropertiesBatchTaskProcessor.java",
                "executors/LegacySetSystemPropertiesBatchTaskProcessor.java",
                "executors/LegacyUpdateReadAclsBatchTaskProcessor.java")) {
            assertTrue(Files.notExists(Path.of("src/main/java/com/hyland/openarch/async/tasks", retired)));
        }
    }

    @Test
    void frameworkAndCoreInstanceAccessIsConfinedToLegacyAdapter() throws Exception {
        var sourceRoot = Path.of("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> {
                        try {
                            String source = Files.readString(path);
                            return source.contains("Framework.") || source.contains("CoreInstance.");
                        } catch (java.io.IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .toList();
            assertTrue(violations.isEmpty(), () -> "Unexpected runtime references: " + violations);
        }
        assertTrue(Files.notExists(Path.of(
                "src/main/java/com/hyland/openarch/async/tasks/LegacyAsyncTasksRuntimeServices.java")));
    }

    @Test
    void taskServiceHasNoComponentRuntimeInheritance() throws Exception {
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
            assertTrue(violations.isEmpty(),
                    () -> "Unexpected component runtime inheritance: " + violations);
        }
        assertTrue(Files.notExists(Path.of(
                "src/main/java/com/hyland/openarch/async/tasks/LegacyTaskServiceComponent.java")));
        assertTrue(Files.notExists(Path.of("src/main/resources/OSGI-INF/async-tasks-service.xml")));
        assertTrue(Files.notExists(Path.of("src/main/resources/OSGI-INF/async-tasks-contrib.xml")));
        assertTrue(Files.notExists(Path.of("src/main/resources/META-INF/MANIFEST.MF")));
        assertTrue(Files.notExists(Path.of("src/main/java/com/hyland/openarch/async/tasks/TaskProcessorDescriptor.java")));
        assertTrue(Files.notExists(Path.of("src/main/java/com/hyland/openarch/async/tasks/TaskRunnerDescriptor.java")));
        for (var source : java.util.List.of("TaskServiceImpl.java", "mem/MemTaskRunner.java", "mem/MemTaskQueue.java")) {
            String content = Files.readString(Path.of("src/main/java/com/hyland/openarch/async/tasks", source));
            assertTrue(!content.contains("LegacyAsyncTasksRuntimeServices") && !content.contains("configuredProcessors == null")
                    && !content.contains("taskService == null"), source);
        }
    }
}
