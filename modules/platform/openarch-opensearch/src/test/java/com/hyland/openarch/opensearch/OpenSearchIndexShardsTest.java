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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.generic.Requests;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClient;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;

@Import({ OpenSearchServiceAutoConfiguration.class, OpenSearchIndexShardsTest.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
class OpenSearchIndexShardsTest extends SpringRepositoryTest {

    private static final String INDEX_PREFIX = "integration-shards-" + UUID.randomUUID();

    private static final String DOCUMENT_INDEX = INDEX_PREFIX + "-doc";

    private static final String VOCABULARY_INDEX = INDEX_PREFIX + "-voc";

    private static final String CONFIGURATION_INDEX = INDEX_PREFIX + "-cfg";

    private static final String LEGACY_INDEX = INDEX_PREFIX + "-legacy";

    private static final String FALLBACK_INDEX = INDEX_PREFIX + "-fallback";

    @Autowired
    OpenSearchService openSearchService;

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        @Bean
        OpenSearchIndexConfig shardDocumentIndex(Environment environment) throws IOException {
            return index(DOCUMENT_INDEX, 6, "opensearch-doc-settings.json", environment);
        }

        @Bean
        OpenSearchIndexConfig shardVocabularyIndex(Environment environment) throws IOException {
            return index(VOCABULARY_INDEX, 1, "opensearch-doc-settings.json", environment);
        }

        @Bean
        OpenSearchIndexConfig shardConfigurationIndex(Environment environment) throws IOException {
            return index(CONFIGURATION_INDEX, 1, "opensearch-doc-settings.json", environment);
        }

        @Bean
        OpenSearchIndexConfig legacyShardIndex(Environment environment) throws IOException {
            int shards = environment.getProperty("opensearch.test.indexNumberOfShards", Integer.class, 2);
            return index(LEGACY_INDEX, shards, "opensearch-doc-settings.json", environment);
        }

        @Bean
        OpenSearchIndexConfig fallbackShardIndex(Environment environment) throws IOException {
            return new OpenSearchIndexConfig(FALLBACK_INDEX, "test", "doc", false, null,
                    resource("opensearch-doc-settings.json", environment),
                    resource("default-doc-dynamic-settings.json", environment),
                    resource("opensearch-doc-mapping.json", environment),
                    new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static OpenSearchIndexConfig index(String name, Integer shards, String settings, Environment environment)
                throws IOException {
            return new OpenSearchIndexConfig(name, "test", "doc", false, shards,
                    resource(settings, environment), resource("default-doc-dynamic-settings.json", environment),
                    resource("opensearch-doc-mapping.json", environment),
                    new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static String resource(String name, Environment environment) throws IOException {
            String content = new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
            return environment.resolvePlaceholders(content.replace(":=", ":"));
        }
    }

    @Test
    void appliesConfiguredShardCountsAndFallsBackToSettings() throws Exception {
        OpenSearchRestClient client = (OpenSearchRestClient) openSearchService.getClient();
        assertThat(numberOfShardsOf(client, DOCUMENT_INDEX)).isEqualTo("6");
        assertThat(numberOfShardsOf(client, VOCABULARY_INDEX)).isEqualTo("1");
        assertThat(numberOfShardsOf(client, CONFIGURATION_INDEX)).isEqualTo("1");
        assertThat(numberOfShardsOf(client, LEGACY_INDEX)).isEqualTo("2");
        assertThat(numberOfShardsOf(client, FALLBACK_INDEX)).isEqualTo("1");
    }

    private String numberOfShardsOf(OpenSearchRestClient client, String index) throws Exception {
        var request = Requests.builder()
                .method("GET").endpoint("/%s/_settings".formatted(index)).build();
        try (var response = client.performRequestWithTracing(request)) {
            var json = client.getObjectMapper().readTree(response.getBody().get().body());
            return json.get(index).get("settings").get("index").get("number_of_shards").asString();
        }
    }

    @AfterEach
    void removeTestIndexes() {
        OpenSearchRestClient client = (OpenSearchRestClient) openSearchService.getClient();
        List.of(DOCUMENT_INDEX, VOCABULARY_INDEX, CONFIGURATION_INDEX, LEGACY_INDEX, FALLBACK_INDEX)
                .forEach(index -> {
                    if (client.indexExists(index)) {
                        client.deleteIndex(index, 300);
                    }
                });
    }
}
