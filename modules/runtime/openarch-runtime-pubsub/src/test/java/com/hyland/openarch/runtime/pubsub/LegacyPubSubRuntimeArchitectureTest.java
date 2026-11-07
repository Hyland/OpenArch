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
package com.hyland.openarch.runtime.pubsub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

class LegacyPubSubRuntimeArchitectureTest {

    private static final Pattern COMPONENT_RUNTIME_ACCESS = Pattern.compile(
            "(?m)^\\s*(?:import\\s+com\\.hyland\\.openarch\\.runtime\\.model\\.DefaultComponent;|"
                    + "extends\\s+DefaultComponent)");

    @Test
    void componentRuntimeInheritanceIsConfinedToLegacyAdapter() throws Exception {
        try (var files = Files.walk(Path.of("src/main/java/com/hyland/openarch/runtime/pubsub"))) {
            var violations = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(LegacyPubSubRuntimeArchitectureTest::hasComponentRuntimeAccess)
                    .toList();
            assertThat(violations).isEmpty();
        }
    }

    @Test
    void providerXmlAndBundleManifestAreRetired() throws Exception {
        assertThat(Files.notExists(Path.of("src/main/resources/OSGI-INF/pubsub-service.xml"))).isTrue();
        assertThat(Files.notExists(Path.of("src/main/resources/META-INF/MANIFEST.MF"))).isTrue();
        assertThat(Path.of("src/main/java/com/hyland/openarch/runtime/pubsub/LegacyPubSubService.java")).doesNotExist();
    }

    @Test
    void brokerAndItsTestClasspathExcludeTheRuntimeImplementation() throws Exception {
        assertThatThrownBy(() -> Class.forName("com.hyland.openarch.runtime.api.Framework", false,
                getClass().getClassLoader())).isInstanceOf(ClassNotFoundException.class);
        String broker = Files.readString(Path.of(
                "src/main/java/com/hyland/openarch/runtime/pubsub/AbstractPubSubBroker.java"));
        assertThat(broker).doesNotContain("LegacyPubSubService", "protected AbstractPubSubBroker()");
    }

    @Test
    void nativeServiceHasNoComponentRuntimeDependency() throws Exception {
        String service = Files.readString(Path.of("src/main/java/com/hyland/openarch/runtime/pubsub/PubSubServiceImpl.java"));
        assertThat(service).doesNotContain("DefaultComponent", "Framework.");
    }

    private static boolean hasComponentRuntimeAccess(Path file) {
        try {
            return COMPONENT_RUNTIME_ACCESS.matcher(Files.readString(file)).find();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
