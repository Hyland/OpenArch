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
package com.hyland.openarch.ecm.core.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyEventRuntimeArchitectureTest {

    private static final Set<String> LEGACY_ADAPTERS = Set.of(
            "LegacyEventRuntimeServices.java",
            "LegacySchedulerRuntimeServices.java",
            "LegacyTrashBatchTaskProcessor.java",
            "LegacyDocumentEventSenderService.java",
            "LegacyEventServiceImpl.java",
            "LegacyPostCommitEventExecutor.java",
            "GenericEvent.java",
            "ReconnectedEventBundleImpl.java");

    private static final Set<String> LEGACY_COMPONENTS = Set.of();

    private static final Pattern RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+(?:static\\s+)?com\\.hyland\\.openarch\\.runtime\\.api\\.Framework;|Framework\\.|CoreInstance\\.|LegacyEventRuntimeServices\\.)");

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void runtimeAccessIsConfinedToLegacyAdapters() throws Exception {
        var sourceRoot = Path.of("src/main/java/com/hyland/openarch/ecm/core");
        try (var files = Files.walk(sourceRoot)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Runtime access in %s", file)
                            .isIn(LEGACY_ADAPTERS);
                }
                if (COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find()) {
                    assertThat(file.getFileName().toString()).as("Component runtime access in %s", file)
                            .isIn(LEGACY_COMPONENTS);
                }
            }

        }
    }

    @Test
    void eventServiceXmlNoLongerOwnsServiceLifecycle() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/EventService.xml")).doesNotExist();
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/event/impl/EventListenerRegistry.java"))
                .doesNotExist();
        assertThat(Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF")))
                .doesNotContain("EventService.xml");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/event/impl/EventListenerDescriptor.java")))
                .doesNotContain("XNode", "XObject", "XRegistry", "initListener(", "getDeclaredConstructor");
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/event/LegacyEventServiceComponent.java"))
                .doesNotExist();
    }

    @Test
    void documentEventXmlAndExtensionRegistryAreRetired() throws Exception {
        assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF/document-event-sender-service.xml"))).isTrue();
        assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF/document-event-raiser-service.xml"))).isTrue();
        assertThat(Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF")))
                .doesNotContain("document-event-raiser-service.xml", "document-event-sender-service.xml");
        assertThat(Files.notExists(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/event/raiser/DocumentEventRaiserRegistry.java"))).isTrue();
    }

    @Test
    void schedulerXmlRegistryAndReflectiveConstructionAreRetired() throws Exception {
        assertThat(Path.of("src/main/resources/OSGI-INF/scheduler-service.xml")).doesNotExist();
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/scheduler/LegacySchedulerServiceComponent.java"))
                .doesNotExist();
        assertThat(Path.of("src/main/java/com/hyland/openarch/ecm/core/scheduler/ScheduleDescriptor.java"))
                .doesNotExist();
        assertThat(Files.readString(Path.of("src/main/resources/META-INF/MANIFEST.MF")))
                .doesNotContain("scheduler-service.xml");
        assertThat(Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/scheduler/ScheduledJobRunner.java")))
                .doesNotContain("LegacySchedulerRuntimeServices", "Class.forName", "getDeclaredConstructor",
                        "catch (NullPointerException");
    }

    @Test
    void nativeSchedulerContextsHideFrameworkInsteadOfMockingIt() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/scheduler/NativeSchedulerAutoConfigurationTest.java"));
        assertThat(source).doesNotContain("mockStatic(Framework.class)")
                .contains("new FilteredClassLoader(\"com.hyland.openarch.runtime.api.Framework\")");
        var runner = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/scheduler/NativeScheduledJobRunnerTest.java"));
        assertThat(runner).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }

    @Test
    void nativeReconnectedBundleTestUsesInjectedSessionAccess() throws Exception {
        var source = Files.readString(Path.of(
                "src/test/java/com/hyland/openarch/ecm/core/event/impl/NativeReconnectedEventBundleTest.java"));
        assertThat(source).doesNotContain("import com.hyland.openarch.runtime.api.Framework;",
                "mockStatic(Framework.class)", "Framework.getService");
    }
}
