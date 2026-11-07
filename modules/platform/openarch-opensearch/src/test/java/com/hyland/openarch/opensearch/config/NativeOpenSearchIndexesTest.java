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
package com.hyland.openarch.opensearch.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.opensearch.LegacyOpenSearchRuntimeServices;

import tools.jackson.databind.ObjectMapper;

class NativeOpenSearchIndexesTest {

    @Test
    void compatibilityDefaultsAreDeferredAndUseBootstrapPropertiesAndConfigurationDirectory(@TempDir Path directory)
            throws Exception {
        Files.writeString(directory.resolve("opensearch-doc-dynamic-settings.json"),
                "{\"index.mapping.total_fields.limit\":\"${compatibility.fieldLimit:=1200}\"}");
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(DefaultOpenSearchIndexesAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBeanFactory().containsSingleton("documentsSearchIndex")).isFalse();
                        legacy.verifyNoInteractions();
                        legacy.when(LegacyOpenSearchRuntimeServices::getConfigurationDirectory).thenReturn(directory);
                        legacy.when(() -> LegacyOpenSearchRuntimeServices.getProperty("opensearch.indexName"))
                                .thenReturn("compatibility");
                        legacy.when(() -> LegacyOpenSearchRuntimeServices.getProperty("opensearch.indexNumberOfShards"))
                                .thenReturn("3");
                        legacy.when(() -> LegacyOpenSearchRuntimeServices.getProperty("compatibility.fieldLimit"))
                                .thenReturn("1900");
                        assertThat(context.getBeansOfType(OpenSearchIndexConfig.class)).hasSize(4);
                        var documents = context.getBean("documentsSearchIndex", OpenSearchIndexConfig.class);
                        assertThat(documents.getName()).isEqualTo("compatibility");
                        assertThat(documents.getNumberOfShards()).isEqualTo(3);
                        assertThat(documents.getDynamicSettings()).contains("1900").doesNotContain("${");
                        assertThat(documents.getIncludes()).containsExactly("sys_*");
                        assertThat(documents.getExcludes()).containsExactly("sys_fulltextBinary");
                        assertThat(context.getBean("vocabulariesSearchIndex", OpenSearchIndexConfig.class)
                                .getRepositoryName()).isEqualTo("default_vocabularies");
                        assertThat(context.getBean("configurationSearchIndex", OpenSearchIndexConfig.class)
                                .getRepositoryName()).isEqualTo("default_configuration");
                        assertThat(context.getBean("embeddingsSearchIndex", OpenSearchIndexConfig.class)
                                .getName()).isEqualTo("nuxeo_embeddings");
                    });
        }
    }

    @Test
    void applicationCanReplaceANamedDefaultWithTypedDisabledOrExternallyManagedMetadata() {
        var documents = new OpenSearchIndexConfig("external", "default", "doc", false, null, "{}", "{}", "{}",
                new String[] { "sys_*" }, new String[0]);
        documents.setEnabled(false);
        documents.setCreate(false);
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DefaultOpenSearchIndexesAutoConfiguration.class))
                .withBean("documentsSearchIndex", OpenSearchIndexConfig.class, () -> documents).run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("documentsSearchIndex")).isSameAs(documents);
                    assertThat(context.getBeansOfType(OpenSearchIndexConfig.class)).hasSize(4);
                    assertThat(documents.mustCreate()).isFalse();
                    assertThat(documents.isEnabled()).isFalse();
                });
    }

    @Test
    void explicitWriteAliasCanBeConfiguredForDefaultIndex() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(DefaultOpenSearchIndexesAutoConfiguration.class))
                .withPropertyValues("opensearch.writeAlias=external-write-alias").run(context -> {
                    assertThat(context).hasNotFailed();
                    var documents = context.getBean("documentsSearchIndex", OpenSearchIndexConfig.class);
                    assertThat(documents.hasExplicitWriteIndex()).isTrue();
                    assertThat(documents.writeIndexOrAlias()).isEqualTo("external-write-alias");
                });
    }

    @Test
    void defaultsPreserveFourXmlDefinitionsAndResourcesAndApplyScopedOverrides(@TempDir Path directory) throws Exception {
        Files.writeString(directory.resolve("opensearch-doc-dynamic-settings.json"),
                "{\"index.mapping.total_fields.limit\":\"${native.fieldLimit:=1200}\"}");
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .withConfiguration(AutoConfigurations.of(DefaultOpenSearchIndexesAutoConfiguration.class))
                .withPropertyValues("nuxeo.config.dir=" + directory, "opensearch.indexName=native",
                        "opensearch.indexNumberOfShards=2", "opensearch.vocabularies.indexNumberOfShards=3",
                        "opensearch.configuration.indexNumberOfShards=4", "opensearch.embeddings.indexNumberOfShards=5",
                        "opensearch.indexNumberOfReplicas=1", "native.fieldLimit=1700",
                        "opensearch.vocabularies.writeAlias=vocabularies-write",
                        "opensearch.manageAlias.enabled=true").run(context -> {
                            assertThat(context).hasNotFailed();
                            assertThat(context.getBeansOfType(OpenSearchIndexConfig.class)).hasSize(4);
                            var documents = context.getBean("documentsSearchIndex", OpenSearchIndexConfig.class);
                            assertThat(documents.getName()).isEqualTo("native");
                            assertThat(documents.getRepositoryName()).isEqualTo("default");
                            assertThat(documents.getIncludes()).containsExactly("sys_*");
                            assertThat(documents.getExcludes()).containsExactly("sys_fulltextBinary");
                            assertThat(documents.manageAlias()).isTrue();
                            assertThat(documents.writeIndexOrAlias()).isEqualTo("native-write");
                            var mapper = new ObjectMapper();
                            assertThat(mapper.readTree(documents.getSettings()).get("number_of_shards").asInt())
                                    .isEqualTo(2);
                            assertThat(mapper.readTree(documents.getSettings()).get("number_of_replicas").asInt())
                                    .isEqualTo(1);
                            assertThat(documents.getDynamicSettings()).contains("1700").doesNotContain("${");
                            var vocabularies = context.getBean("vocabulariesSearchIndex", OpenSearchIndexConfig.class);
                            assertThat(vocabularies.getNumberOfShards()).isEqualTo(3);
                            assertThat(vocabularies.writeIndexOrAlias()).isEqualTo("vocabularies-write");
                            assertThat(context.getBean("configurationSearchIndex", OpenSearchIndexConfig.class)
                                    .getNumberOfShards()).isEqualTo(4);
                            var embeddings = context.getBean("embeddingsSearchIndex", OpenSearchIndexConfig.class);
                            assertThat(embeddings.isEmbeddingsIndex()).isTrue();
                            assertThat(embeddings.getNumberOfShards()).isEqualTo(5);
                            assertThat(embeddings.getMapping()).doesNotContain("${");
                        });
    }
}
