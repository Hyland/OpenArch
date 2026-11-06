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

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.util.PropertyPlaceholderHelper;

/** Native equivalents of the four default index contributions and their module-relative JSON resources. */
@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
public class DefaultOpenSearchIndexesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "documentsSearchIndex")
    OpenSearchIndexConfig documentsSearchIndex(Environment environment,
            @Value("${nuxeo.config.dir:${nuxeo.server.dir:nxserver}/config}") Path directory) {
        return index(environment, directory, "", "default", "nuxeo", false);
    }

    @Bean
    @ConditionalOnMissingBean(name = "vocabulariesSearchIndex")
    OpenSearchIndexConfig vocabulariesSearchIndex(Environment environment,
            @Value("${nuxeo.config.dir:${nuxeo.server.dir:nxserver}/config}") Path directory) {
        return index(environment, directory, "vocabularies.", "default_vocabularies", "nuxeo_vocabularies", false);
    }

    @Bean
    @ConditionalOnMissingBean(name = "configurationSearchIndex")
    OpenSearchIndexConfig configurationSearchIndex(Environment environment,
            @Value("${nuxeo.config.dir:${nuxeo.server.dir:nxserver}/config}") Path directory) {
        return index(environment, directory, "configuration.", "default_configuration", "nuxeo_configuration", false);
    }

    @Bean
    @ConditionalOnMissingBean(name = "embeddingsSearchIndex")
    OpenSearchIndexConfig embeddingsSearchIndex(Environment environment,
            @Value("${nuxeo.config.dir:${nuxeo.server.dir:nxserver}/config}") Path directory) {
        return index(environment, directory, "embeddings.", "default", "nuxeo_embeddings", true);
    }

    private OpenSearchIndexConfig index(Environment environment, Path directory, String prefix, String repository,
            String defaultName, boolean embeddings) {
        String type = embeddings ? "embeddings" : "doc";
        String base = "opensearch-" + type;
        return new OpenSearchIndexConfig(environment.getProperty("opensearch." + prefix + "indexName", defaultName),
                repository, type, environment.getProperty("opensearch.manageAlias.enabled", Boolean.class, false),
                environment.getProperty("opensearch." + prefix + "writeAlias"),
                environment.getProperty("opensearch." + prefix + "indexNumberOfShards", Integer.class, 1),
                content(base + "-settings.json", directory, environment),
                content(base + "-dynamic-settings.json", directory, environment),
                content(base + "-mapping.json", directory, environment),
                new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
    }

    private String content(String name, Path directory, Environment environment) {
        Path file = directory.resolve(name);
        Resource resource = Files.exists(file) ? new FileSystemResource(file)
                : new ClassPathResource(name, OpenSearchIndexConfig.class.getClassLoader());
        try {
            return new PropertyPlaceholderHelper("${", "}", ":=", null, false)
                    .replacePlaceholders(resource.getContentAsString(UTF_8), environment::getProperty);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load OpenSearch resource: " + resource, e);
        }
    }
}
