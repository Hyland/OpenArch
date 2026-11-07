/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.opensearch.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.opensearch.OpenSearchServiceAutoConfiguration;
import com.hyland.openarch.opensearch.SearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchIndexStoreStats;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;

@Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
        TestService.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public class TestService extends SpringRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        @Bean
        OpenSearchIndexConfig testIndex() throws IOException {
            return index("integration-service-docs", "test");
        }

        @Bean
        OpenSearchIndexConfig vocabularyIndex() throws IOException {
            return index("integration-service-vocabularies", "test_vocabularies");
        }

        @Bean
        OpenSearchIndexConfig configurationIndex() throws IOException {
            return index("integration-service-configuration", "test_configuration");
        }

        private static OpenSearchIndexConfig index(String name, String repository) throws IOException {
            return new OpenSearchIndexConfig(name, repository, "doc", false, 1,
                    resource("default-doc-settings.json"), resource("default-doc-dynamic-settings.json"),
                    resource("default-doc-mapping.json"), new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static String resource(String name) throws IOException {
            return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
        }
    }

    @Autowired
    OpenSearchService searchService;

    @BeforeEach
    void recreateIndexes() {
        searchService.initIndexes(true);
    }

    @Test
    public void checkDeclaredServices() throws Exception {
        assertNotNull(searchService);

        @SuppressWarnings("resource") // owned by the Spring context
        OpenSearchClient client = searchService.getClient();
        assertNotNull(client);

        assertEquals(0, searchService.getTotalCommandProcessed());
        assertFalse(searchService.isIndexingInProgress());
        assertEquals(3, searchService.getRepositoryNames().size());
    }

    @Test
    public void verifyNodeStartedWithConfig() throws Exception {
        assertTrue(searchService.getClient().waitForYellowStatus(null, 10));
    }

    @Test
    public void verifyPrepareWaitForIndexing() throws Exception {
        Future<Boolean> futureRet = searchService.prepareWaitForIndexing();
        assertFalse(futureRet.isCancelled());
        assertTrue(futureRet.get());
        assertTrue(futureRet.isDone());
        assertTrue(futureRet.get());
    }

    @Test
    public void verifyPrepareWaitForIndexingTimeout() throws Exception {
        assertFalse(searchService.isIndexingInProgress());
        searchService.runReindexingWorker("test", "select * FROM SysContent");
        Future<Boolean> futureRet = searchService.prepareWaitForIndexing();
        try {
            futureRet.get(0, TimeUnit.MILLISECONDS);
            assertTrue(futureRet.isDone());
        } catch (TimeoutException e) {
            assertTrue(futureRet.get());
        } finally {
            assertFalse(searchService.isIndexingInProgress());
        }
    }

    @Test
    public void verifyIndexStoreStats() {
        OpenSearchIndexStoreStats stats = searchService.getIndexStoreStats();
        assertTrue(stats.getTotalSize() > 0);
        assertNotNull(stats.getIndexSizes());
    }
}
