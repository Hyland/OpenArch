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

import java.util.LinkedHashMap;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.OnPremChunkTextWriter;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;

import io.dropwizard.metrics5.MetricRegistry;

/** Explicit native backend ownership. Index definitions and worker/listener contributions compose independently. */
@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
public class NativeOpenSearchAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(OpenSearchService.class)
    static class NativeSearch {
        @Bean
        @ConditionalOnMissingBean(EmbeddingsParser.class)
        EmbeddingsParser embeddingsParser() {
            return EmbeddingsParser.newParser();
        }

        @Bean
        @ConditionalOnMissingBean(name = "openSearchClientFactory")
        Supplier<OpenSearchClient> openSearchClientFactory(Environment environment) {
            var factory = new OpenSearchRestClientFactory(environment::getProperty);
            return factory::create;
        }

        @Bean(initMethod = "start", destroyMethod = "stop")
        OpenSearchServiceImpl openSearchService(MetricRegistry metrics, ObjectProvider<OpenSearchIndexConfig> indexes,
                @org.springframework.beans.factory.annotation.Qualifier("openSearchClientFactory")
                Supplier<OpenSearchClient> clients, Environment environment, CoreSessionAccess sessions,
                ObjectProvider<TaskService> tasks, EmbeddingsParser parser, ObjectProvider<OnPremChunkTextWriter> writers,
                RepositoryService repositories) {
            Supplier<java.util.Map<String, OpenSearchIndexConfig>> definitions = () -> {
                var result = new LinkedHashMap<String, OpenSearchIndexConfig>();
                indexes.orderedStream().filter(OpenSearchIndexConfig::isEnabled).forEach(definition -> {
                    if (result.putIfAbsent(definition.getName(), definition) != null) {
                        throw new IllegalArgumentException("Duplicate OpenSearch index definition: " + definition.getName());
                    }
                });
                return result;
            };
            return new OpenSearchServiceImpl(metrics, definitions, clients, environment::getProperty,
                    sessions, tasks::getObject, parser, writers::getIfAvailable);
        }

        @Bean
        SmartInitializingSingleton nativeSearchStartupReindex(OpenSearchServiceImpl service) {
            return service::reindexOnStartup;
        }
    }
}
