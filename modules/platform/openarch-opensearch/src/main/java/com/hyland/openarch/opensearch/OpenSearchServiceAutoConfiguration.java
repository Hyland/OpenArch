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

import static com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration.TASK_SERVICE_PHASE;

import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.common.resilience.ProgrammaticResilienceRegistries;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.OnPremChunkTextWriter;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;
import com.hyland.openarch.runtime.metrics.config.Resilience4jDropwizardMetricsAutoConfiguration;

import io.dropwizard.metrics5.MetricRegistry;

/** Explicit Spring backend ownership. Index definitions and worker/listener contributions compose independently. */
@AutoConfiguration
@ImportAutoConfiguration(Resilience4jDropwizardMetricsAutoConfiguration.class)
public class OpenSearchServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(OpenSearchService.class)
    static class SpringSearch {
        @Bean
        @ConditionalOnMissingBean(EmbeddingsParser.class)
        EmbeddingsParser embeddingsParser() {
            return EmbeddingsParser.newParser();
        }

        @Bean
        @ConditionalOnMissingBean(name = "openSearchClientFactory")
        Supplier<OpenSearchClient> openSearchClientFactory(Environment environment,
                ProgrammaticResilienceRegistries registries) {
            var factory = new OpenSearchRestClientFactory(environment::getProperty, registries);
            return factory::create;
        }

        @Bean
        OpenSearchServiceImpl openSearchService(MetricRegistry metrics, ObjectProvider<OpenSearchIndexConfig> indexes,
                @Qualifier("openSearchClientFactory")
                Supplier<OpenSearchClient> clients, Environment environment, CoreSessionAccess sessions,
                ObjectProvider<TaskService> tasks, ObjectProvider<EmbeddingsParser> parsers,
                ObjectProvider<OnPremChunkTextWriter> writers,
                RepositoryService repositories) {
            return new OpenSearchServiceImpl(metrics,
                    () -> OpenSearchServiceImpl.indexDefinitions(indexes.orderedStream().toList()),
                    clients, environment::getProperty, sessions, tasks::getObject,
                    EmbeddingsParserLoader.load(parsers.orderedStream().toList()), writers::getIfAvailable);
        }

        @Bean
        SmartLifecycle searchStartupReindex(OpenSearchServiceImpl service) {
            return new SmartLifecycle() {
                // Tracks the reindex callback, not the search client initialized by @PostConstruct.
                private volatile boolean started;

                @Override
                public void start() {
                    if (!started) {
                        service.reindexOnStartup();
                        started = true;
                    }
                }

                @Override
                public void stop() {
                    started = false;
                }

                @Override
                public boolean isRunning() {
                    return started;
                }

                @Override
                public int getPhase() {
                    // Reindex waits for task completion, so consumers must be running before it starts.
                    return TASK_SERVICE_PHASE + 100;
                }
            };
        }
    }
}
