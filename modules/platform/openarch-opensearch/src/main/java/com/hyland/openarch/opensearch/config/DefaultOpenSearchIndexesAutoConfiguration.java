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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.util.PropertyPlaceholderHelper;

import com.hyland.openarch.opensearch.LegacyOpenSearchRuntimeServices;

/** Typed equivalents of the four default index contributions and their module-relative JSON resources. */
@AutoConfiguration
public class DefaultOpenSearchIndexesAutoConfiguration {

    @Bean
    @Lazy
    @ConditionalOnMissingBean(name = "documentsSearchIndex")
    OpenSearchIndexConfig documentsSearchIndex(Environment environment) {
        return index(environment, "", "default", "nuxeo", false);
    }

    @Bean
    @Lazy
    @ConditionalOnMissingBean(name = "vocabulariesSearchIndex")
    OpenSearchIndexConfig vocabulariesSearchIndex(Environment environment) {
        return index(environment, "vocabularies.", "default_vocabularies", "nuxeo_vocabularies", false);
    }

    @Bean
    @Lazy
    @ConditionalOnMissingBean(name = "configurationSearchIndex")
    OpenSearchIndexConfig configurationSearchIndex(Environment environment) {
        return index(environment, "configuration.", "default_configuration", "nuxeo_configuration", false);
    }

    @Bean
    @Lazy
    @ConditionalOnMissingBean(name = "embeddingsSearchIndex")
    OpenSearchIndexConfig embeddingsSearchIndex(Environment environment) {
        return index(environment, "embeddings.", "default", "nuxeo_embeddings", true);
    }

    private OpenSearchIndexConfig index(Environment environment, String prefix, String repository,
            String defaultName, boolean embeddings) {
        boolean legacy = "legacy".equals(environment.getProperty("openarch.runtime.mode"));
        Function<String, String> properties = legacy ? name -> {
            String value = LegacyOpenSearchRuntimeServices.getProperty(name);
            return value == null ? environment.getProperty(name) : value;
        } : environment::getProperty;
        Path directory = legacy ? LegacyOpenSearchRuntimeServices.getConfigurationDirectory()
                : Path.of(environment.getProperty("nuxeo.config.dir",
                        environment.getProperty("nuxeo.server.dir", "nxserver") + "/config"));
        String type = embeddings ? "embeddings" : "doc";
        String base = "opensearch-" + type;
        return new OpenSearchIndexConfig(property(properties, "opensearch." + prefix + "indexName", defaultName),
                repository, type, legacy
                        ? Boolean.parseBoolean(property(properties, "opensearch.manageAlias.enabled", "false"))
                        : environment.getProperty("opensearch.manageAlias.enabled", Boolean.class, false),
                properties.apply("opensearch." + prefix + "writeAlias"),
                Integer.valueOf(property(properties, "opensearch." + prefix + "indexNumberOfShards", "1")),
                content(base + "-settings.json", directory, properties),
                content(base + "-dynamic-settings.json", directory, properties),
                content(base + "-mapping.json", directory, properties),
                new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
    }

    private String property(Function<String, String> properties, String name, String defaultValue) {
        String value = properties.apply(name);
        return value == null ? defaultValue : value;
    }

    private String content(String name, Path directory, Function<String, String> properties) {
        Path file = directory.resolve(name);
        Resource resource = Files.exists(file) ? new FileSystemResource(file)
                : new ClassPathResource(name, OpenSearchIndexConfig.class.getClassLoader());
        try {
            return new PropertyPlaceholderHelper("${", "}", ":=", null, false)
                    .replacePlaceholders(resource.getContentAsString(UTF_8), properties::apply);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load OpenSearch resource: " + resource, e);
        }
    }
}
