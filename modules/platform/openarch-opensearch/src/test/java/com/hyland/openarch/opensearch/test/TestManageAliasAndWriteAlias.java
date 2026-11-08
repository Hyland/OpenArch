/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.opensearch.OpenSearchServiceAutoConfiguration;
import com.hyland.openarch.opensearch.SearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.OpenSearchConstants;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.core.IncrementalIndexNameGenerator;

class TestManageAliasAndWriteAlias {

    private static final String MANAGED_ALIAS = "integration-managed-alias-" + UUID.randomUUID();

    private static final String MANAGED_REINDEX_ALIAS = "integration-reindex-alias-" + UUID.randomUUID();

    private static final String EXPLICIT_ALIAS_INDEX = "integration-write-alias-index-" + UUID.randomUUID();

    private static final String EXPLICIT_WRITE_ALIAS = "integration-explicit-write-alias-" + UUID.randomUUID();

    private static OpenSearchIndexConfig index(String name, boolean manageAlias, String writeAlias) throws IOException {
        return new OpenSearchIndexConfig(name, "test", "doc", manageAlias, writeAlias, 1,
                resource("default-doc-settings.json"), resource("default-doc-dynamic-settings.json"),
                resource("default-doc-mapping.json"), new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
    }

    private static String resource(String name) throws IOException {
        return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static void deleteAliasTarget(OpenSearchService service, String alias) {
        if (service.getClient().aliasExists(alias)) {
            service.getClient().deleteIndex(service.getClient().getFirstIndexForAlias(alias), 30);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DefaultIndexConfiguration {
        @Bean
        OpenSearchIndexConfig testIndex() throws IOException {
            return index("nxutest", false, null);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ManagedAliasConfiguration {
        @Bean
        OpenSearchIndexConfig testIndex() throws IOException {
            return index(MANAGED_ALIAS, true, null);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ManagedReindexConfiguration {
        @Bean
        OpenSearchIndexConfig testIndex() throws IOException {
            return index(MANAGED_REINDEX_ALIAS, true, null);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ExplicitWriteAliasConfiguration {
        @Bean
        OpenSearchIndexConfig testIndex() throws IOException {
            return index(EXPLICIT_ALIAS_INDEX, false, EXPLICIT_WRITE_ALIAS);
        }
    }

    @Nested
    @Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
            DefaultIndexConfiguration.class })
    @TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
    class DefaultIndexTests extends SpringRepositoryTest {

        @Autowired
        OpenSearchService oss;

        @BeforeEach
        void initializeTestIndex() {
            oss.dropAndInitRepositoryIndex("test");
        }

        @AfterEach
        void deleteTestIndex() {
            if (oss.getClient().indexExists("nxutest")) {
                oss.getClient().deleteIndex("nxutest", 30);
            }
        }

        @Test
        void clientAliasMethods() {
            @SuppressWarnings("resource") // owned by the Spring context
            OpenSearchClient client = oss.getClient();
            assertFalse(client.aliasExists("unknown-name"), "Expecting alias does not exist");
            assertFalse(client.indexExists("unknown-name"), "Expecting alias does not exist");

            String index = "a-test-index";
            assertFalse(client.indexExists(index));
            client.createIndex(index, "{\"index\" : {\"number_of_shards\" : 1, \"number_of_replicas\" : 0}}");
            assertTrue(client.indexExists(index));
            assertFalse(client.aliasExists(index));

            String alias = "a-test-alias";
            client.updateAlias(alias, index);
            assertTrue(client.aliasExists(alias));
            assertTrue(client.indexExists(alias));
            assertEquals(index, client.getFirstIndexForAlias(alias));
            assertThrows(IllegalArgumentException.class, () -> client.deleteIndex(alias, 10));
            client.deleteIndex(index, 10);
            assertFalse(client.indexExists(alias));
            assertFalse(client.aliasExists(alias));
            assertFalse(client.indexExists(index));
        }

        @Test
        void defaultIndexIsNotAnAlias() {
            String index = oss.getIndexNameForRepository("test");
            assertEquals("nxutest", index);
            assertTrue(oss.getClient().indexExists(index));
            assertEquals(index, oss.getWriteIndexName(index));
            assertFalse(oss.getClient().aliasExists(index));
        }
    }

    @Nested
    @Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
            ManagedAliasConfiguration.class })
    @TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
    class ManagedAliasTests extends SpringRepositoryTest {

        @Autowired
        OpenSearchService oss;

        @AfterEach
        void deleteManagedIndex() {
            deleteAliasTarget(oss, MANAGED_ALIAS);
        }

        @Test
        void managedAliasTracksIndexRecreation() {
            String repo = "test";
            String alias = oss.getIndexNameForRepository(repo);
            assertEquals(MANAGED_ALIAS, alias);
            assertTrue(oss.getClient().aliasExists(alias));

            String writeAlias = oss.getWriteIndexName(alias);
            assertEquals(MANAGED_ALIAS + "-write", writeAlias);
            assertTrue(oss.getClient().aliasExists(writeAlias));

            String searchIndex = oss.getClient().getFirstIndexForAlias(alias);
            String writeIndex = oss.getClient().getFirstIndexForAlias(writeAlias);
            assertEquals(searchIndex, writeIndex);
            assertTrue(oss.getClient().indexExists(searchIndex));
            assertTrue(writeIndex.startsWith(MANAGED_ALIAS + "-0"), writeIndex);
            assertTrue(oss.getClient().mappingExists(alias, OpenSearchConstants.DOC_TYPE));
            assertEquals(repo, oss.getRepositoryForIndex(searchIndex));

            oss.dropAndInitRepositoryIndex(repo);

            String newIndex = new IncrementalIndexNameGenerator().getNextIndexName(alias, writeIndex);
            assertEquals(newIndex, oss.getClient().getFirstIndexForAlias(alias));
            assertEquals(newIndex, oss.getClient().getFirstIndexForAlias(writeAlias));
            assertEquals(MANAGED_ALIAS + "-write", writeAlias);
        }

    }

    @Nested
    @Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
            ManagedReindexConfiguration.class })
    @TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
    class ManagedReindexTests extends SpringRepositoryTest {

        @Autowired
        OpenSearchService oss;

        @Autowired
        TaskService tasks;

        @AfterEach
        void deleteManagedIndex() {
            deleteAliasTarget(oss, MANAGED_REINDEX_ALIAS);
        }

        @Test
        void reindexMovesManagedSearchAliasToCompletedWriteIndex() throws Exception {
            String repo = "test";
            String searchAlias = oss.getIndexNameForRepository(repo);
            String writeAlias = oss.getWriteIndexName(searchAlias);

            oss.dropAndInitRepositoryIndex(repo, false);

            String searchIndex = oss.getClient().getFirstIndexForAlias(searchAlias);
            String writeIndex = oss.getClient().getFirstIndexForAlias(writeAlias);
            assertNotEquals(searchIndex, writeIndex);
            assertEquals(repo, oss.getRepositoryForIndex(searchIndex));

            oss.runReindexingWorker(repo, "SELECT sys_id FROM SysContent", true);
            assertTrue(tasks.awaitCompletion(Duration.ofSeconds(20)));
            assertTrue(oss.prepareWaitForIndexing().get(20, TimeUnit.SECONDS));

            String searchIndexUpdated = oss.getClient().getFirstIndexForAlias(searchAlias);
            writeIndex = oss.getClient().getFirstIndexForAlias(writeAlias);
            assertNotEquals(searchIndex, searchIndexUpdated);
            assertEquals(searchIndexUpdated, writeIndex);
            assertEquals(repo, oss.getRepositoryForIndex(searchIndexUpdated));
        }
    }

    @Nested
    @Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
            ExplicitWriteAliasConfiguration.class })
    @TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
    class ExplicitWriteAliasTests extends SpringRepositoryTest {

        @Autowired
        OpenSearchService oss;

        @AfterEach
        void deleteTestIndex() {
            if (oss.getClient().indexExists(EXPLICIT_ALIAS_INDEX)) {
                oss.getClient().deleteIndex(EXPLICIT_ALIAS_INDEX, 30);
            }
        }

        @Test
        void usesExplicitWriteAlias() {
            String index = oss.getIndexNameForRepository("test");
            assertEquals(EXPLICIT_ALIAS_INDEX, index);
            assertEquals(EXPLICIT_WRITE_ALIAS, oss.getWriteIndexName(index));
        }
    }
}
