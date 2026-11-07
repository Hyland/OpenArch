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
package com.hyland.openarch.opensearch;

import java.util.function.Supplier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.OnPremChunkTextWriter;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;

import io.dropwizard.metrics5.MetricRegistry;

@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacyOpenSearchAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(OpenSearchService.class)
    static class DefaultCompatibilitySearch {

        @Bean
        @Lazy
        @ConditionalOnMissingBean(EmbeddingsParser.class)
        EmbeddingsParser embeddingsParser(@Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path directory)
                throws IOException {
            Files.createDirectories(directory);
            return EmbeddingsParser.newParser(directory);
        }

        @Bean
        @Lazy
        @ConditionalOnMissingBean(name = "openSearchClientFactory")
        Supplier<OpenSearchClient> openSearchClientFactory(Environment environment) {
            var factory = new OpenSearchRestClientFactory(environment::getProperty);
            return factory::create;
        }

        @Bean(initMethod = "start", destroyMethod = "stop")
        @Lazy
        OpenSearchServiceImpl legacyOpenSearchService(MetricRegistry metrics,
                ObjectProvider<OpenSearchIndexConfig> indexes,
                @Qualifier("openSearchClientFactory") Supplier<OpenSearchClient> clients,
                CoreSessionAccess sessions, ObjectProvider<TaskService> tasks,
                ObjectProvider<EmbeddingsParser> parsers, ObjectProvider<OnPremChunkTextWriter> writers,
                Environment environment) {
            return new OpenSearchServiceImpl(metrics,
                    () -> OpenSearchServiceImpl.indexDefinitions(indexes.orderedStream().toList()),
                    clients, environment::getProperty, sessions, tasks::getObject,
                    EmbeddingsParserLoader.load(parsers.orderedStream().toList()), writers::getIfAvailable,
                    () -> environment.getProperty("com.hyland.openarch.runtime.testing", Boolean.class, false));
        }

        @Bean
        @Order(-140)
        ApplicationRunner initializeCompatibilitySearch(ObjectProvider<OpenSearchServiceImpl> services) {
            return arguments -> services.getObject().reindexOnStartup();
        }
    }

    @Bean
    LegacyServiceBinding<OpenSearchService> legacyOpenSearchBinding(ObjectProvider<OpenSearchService> services) {
        return new LegacyServiceBinding<>(OpenSearchService.class, services::getObject);
    }
}
