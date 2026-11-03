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
package com.hyland.openarch.rest.query.test;

import java.io.IOException;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.util.PropertyPlaceholderHelper;

import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;

@TestConfiguration(proxyBeanMethods = false)
public class NativeQueryEmbeddingsTestConfiguration {

    @Bean
    OpenSearchIndexConfig queryTestEmbeddingsIndex(Environment environment) throws IOException {
        return new OpenSearchIndexConfig("native-query-embeddings-" + UUID.randomUUID(), "test", "embeddings",
                false, 1, resource("opensearch-embeddings-settings.json", environment),
                resource("opensearch-embeddings-dynamic-settings.json", environment),
                resource("opensearch-embeddings-mapping.json", environment),
                new String[] { "*" }, new String[] { "sys_fulltextBinary" });
    }

    @Bean(destroyMethod = "close")
    AutoCloseable queryTestEmbeddingsIndexCleanup(OpenSearchService search,
            @Qualifier("queryTestEmbeddingsIndex") OpenSearchIndexConfig index) {
        return () -> {
            if (search.getClient().indexExists(index.getName())) {
                search.getClient().deleteIndex(index.getName(), 30);
            }
        };
    }

    private static String resource(String name, Environment environment) throws IOException {
        return new PropertyPlaceholderHelper("${", "}", ":=", null, false)
                .replacePlaceholders(NativeQueryAPITestConfiguration.resource(name), environment::getProperty);
    }
}
