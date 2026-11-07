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
package com.hyland.openarch.ecm.core.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BlobConfigurationOwnershipTest {

    @Test
    void standaloneStoresRequireAnExplicitOwner() {
        assertThatThrownBy(() -> new EmptyBlobStore("empty", "empty", KeyStrategyDocId.instance(), null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new InMemoryBlobStore("memory", "memory", null, KeyStrategyDocId.instance(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void explicitDeploymentPropertiesRetainProviderFirstPrecedenceAndBlankFallbacks() {
        var lookups = new ArrayList<String>();
        var config = new PropertyBasedConfiguration("deployment", Map.of("own", "provider", "blank", " "), name -> {
            lookups.add(name);
            return Map.of("deployment.own", "unused", "deployment.blank", "deployment",
                    "deployment.empty", " ").get(name);
        });
        assertThat(config.getProperty("own")).isEqualTo("provider");
        assertThat(lookups).isEmpty();
        assertThat(config.getProperty("blank")).isEqualTo("deployment");
        assertThat(config.getProperty("missing", "fallback")).isEqualTo("fallback");
        assertThat(config.getProperty("empty", "fallback")).isEqualTo("fallback");
        assertThat(lookups).containsExactly("deployment.blank", "deployment.missing", "deployment.empty");
    }

    @Test
    void propertiesOnlyConfigurationDoesNotAcquireDeploymentValues() {
        var config = new PropertyBasedConfiguration(Map.of("enabled", "true", "count", "12"));
        assertThat(config.getBooleanProperty("enabled")).isTrue();
        assertThat(config.getIntProperty("count")).isEqualTo(12);
        assertThat(config.getProperty("missing", "fallback")).isEqualTo("fallback");
        assertThat(config.systemPropertyPrefix).isNull();
        assertThatThrownBy(() -> new PropertyBasedConfiguration("deployment", Map.of(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void digestSettingsUseOnlyTheirSuppliedProperties() {
        var config = new DigestConfiguration(Map.of("digest", "sha-512", "digestAsync", "true"));
        assertThat(config.digestAlgorithm).isEqualTo("SHA-512");
        assertThat(config.digestAsync).isTrue();
        var explicit = new DigestConfiguration("SHA-256");
        assertThat(explicit.digestAlgorithm).isEqualTo("SHA-256");
        assertThat(explicit.digestAsync).isFalse();
        assertThat(explicit.properties).isEmpty();
    }

    @Test
    void cacheSettingsUseTheSuppliedDirectoryWithoutCreatingAnotherOne(@TempDir Path directory) throws Exception {
        var config = new CachingConfiguration("deployment", Map.of("cachecount", "3"), directory,
                name -> Map.of("deployment.cachesize", "2MB", "deployment.cacheminage", "7").get(name));
        assertThat(config.dir).isEqualTo(directory);
        assertThat(config.maxCount).isEqualTo(3);
        assertThat(config.maxSize).isEqualTo(2 * 1024 * 1024);
        assertThat(config.minAge).isEqualTo(7);
        try (var files = Files.list(directory)) {
            assertThat(files.toList()).isEqualTo(List.of());
        }
        assertThatThrownBy(() -> new CachingConfiguration(Map.of(), null)).isInstanceOf(NullPointerException.class);
    }
}
