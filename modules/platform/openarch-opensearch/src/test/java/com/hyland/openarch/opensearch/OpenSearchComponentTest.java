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
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;
import static com.hyland.openarch.opensearch.OpenSearchConstants.REINDEX_ON_STARTUP_PROPERTY;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.junit.jupiter.api.extension.ExtendWith;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.opensearch.OpenSearchServiceAutoConfiguration;
import com.hyland.openarch.opensearch.SearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClient;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import org.opensearch.client.opensearch.generic.Request;
import org.opensearch.client.opensearch.generic.Requests;
import org.opensearch.client.opensearch.generic.Response;

import tools.jackson.databind.JsonNode;

@Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
        OpenSearchComponentTest.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
@ExtendWith(OutputCaptureExtension.class)
class OpenSearchComponentTest extends SpringRepositoryTest {

    private static final int TIMEOUT_DELETE_SECOND = 300;

    private static final int NB_CREATED_DOCUMENTS = 6;

    private static final AtomicBoolean REINDEX_ON_STARTUP = new AtomicBoolean();

    @Autowired
    protected OpenSearchService openSearchService;

    @Autowired
    protected TaskService asyncTasksService;

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        @Bean
        OpenSearchIndexConfig testIndex() throws IOException {
            return index("nxutest", "test", 1, "default-doc-settings.json", "default-doc-dynamic-settings.json",
                    "default-doc-mapping.json");
        }

        private static OpenSearchIndexConfig index(String name, String repository, int shards, String settings,
                String dynamicSettings, String mapping) throws IOException {
            return new OpenSearchIndexConfig(name, repository, "doc", false, shards, resource(settings),
                    resource(dynamicSettings), resource(mapping),
                    new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static String resource(String name) throws IOException {
            return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
        }
    }

    @DynamicPropertySource
    static void registerReindexOnStartupProperty(DynamicPropertyRegistry registry) {
        registry.add(REINDEX_ON_STARTUP_PROPERTY, () -> Boolean.toString(REINDEX_ON_STARTUP.get()));
    }

    private final boolean syncMode = false;

    private int commandProcessed;

    @BeforeEach
    void initializeTestIndex() {
        REINDEX_ON_STARTUP.set(false);
        openSearchService.dropAndInitRepositoryIndex(session.getRepositoryName());
    }

    @Test
    public void shouldReindexRepositoriesOnStartUp(CapturedOutput output) throws Exception {
        buildDocs();
        startTransaction();
        REINDEX_ON_STARTUP.set(true);
        ((OpenSearchServiceImpl) openSearchService).reindexOnStartup();
        waitForCompletion();
        assertNumberOfCommandProcessed(NB_CREATED_DOCUMENTS); // A reindex for the section folder doc and the 5 children
                                                              // created at the beginning
        List<String> events = output.getAll().lines().filter(line -> line.contains("Indexing repository: ")).toList();
        assertThat(events).hasSize(1);
        events.forEach(event -> assertThat(event).contains("Indexing repository: "));
    }

    @Test
    public void shouldNotReindexIfFlagIsFalse() throws Exception {
        buildDocs();
        startTransaction();
        REINDEX_ON_STARTUP.set(false);
        ((OpenSearchServiceImpl) openSearchService).reindexOnStartup();
        waitForCompletion();
        assertNumberOfCommandProcessed(0);
    }

    @Test
    public void shouldNotOverrideMappingWhenReindexingOnStartup() throws Exception {
        buildDocs();

        // Update the default mapping, it requires the index to be removed and recreated with the new mapping
        OpenSearchRestClient client = (OpenSearchRestClient) openSearchService.getClient();
        var indexRepo = openSearchService.getIndexNameForRepository(session.getRepositoryName());
        client.deleteIndex(indexRepo, TIMEOUT_DELETE_SECOND);
        var mappingJson = SearchConfiguration.resource("test-mapping.json");
        var settingsJson = SearchConfiguration.resource("test-settings.json");
        client.createIndex(indexRepo, settingsJson);
        client.createMapping(indexRepo, "doc", mappingJson);

        startTransaction();
        // When the reindex is triggered
        REINDEX_ON_STARTUP.set(true);
        ((OpenSearchServiceImpl) openSearchService).reindexOnStartup();
        waitForCompletion();
        assertNumberOfCommandProcessed(NB_CREATED_DOCUMENTS);

        // Then, the mapping should not have been overridden
        Request request = Requests.builder() //
                                  .method("GET").endpoint("/%s/_mapping".formatted(indexRepo)).build();
        try (Response response = client.performRequestWithTracing(request)) {
            // unfortunately JacksonJsonProvider.createReader is unimplemented, so use Jackson directly
            JsonNode jsonNode = client.getObjectMapper().readTree(response.getBody().get().body());
            String type = jsonNode.get(indexRepo)
                                  .get("mappings")
                                  .get("properties")
                                  .get(SYS_CREATED)
                                  .get("type")
                                  .asString();
            assertThat(type).isEqualTo("text");
        }
    }

    @Test
    public void shouldUpdateIndexDynamicSettingWhenReindexingOnStartup() throws Exception {
        buildDocs();

        // create the index with default settings
        OpenSearchRestClient client = (OpenSearchRestClient) openSearchService.getClient();
        var indexRepo = openSearchService.getIndexNameForRepository(session.getRepositoryName());
        client.deleteIndex(indexRepo, TIMEOUT_DELETE_SECOND);
        var settingsJson = SearchConfiguration.resource("test-settings.json");
        client.createIndex(indexRepo, settingsJson);
        JsonNode createIndexSettings = getApiResponse(client, indexRepo, "settings");
        String totalFieldsLimit;
        totalFieldsLimit = createIndexSettings.get(indexRepo)
                                              .get("settings")
                                              .get("index")
                                              .get("mapping")
                                              .get("total_fields")
                                              .get("limit")
                                              .asString();

        assertThat(totalFieldsLimit).isEqualTo("1000");

        // update the index with opensearch dynamic settings
        var dynamicSettingsJson = SearchConfiguration.resource("test-dynamic-settings.json");
        client.updateIndexDynamicSettings(indexRepo, dynamicSettingsJson);
        JsonNode updateIndexSettings = getApiResponse(client, indexRepo, "settings");
        totalFieldsLimit = updateIndexSettings.get(indexRepo)
                                              .get("settings")
                                              .get("index")
                                              .get("mapping")
                                              .get("total_fields")
                                              .get("limit")
                                              .asString();

        assertThat(totalFieldsLimit).isEqualTo("1500");

        // re-applying same index dynamic settings should not cause exceptions
        client.updateIndexDynamicSettings(indexRepo, dynamicSettingsJson);
        JsonNode reapplyIndexSettings = getApiResponse(client, indexRepo, "settings");
        totalFieldsLimit = reapplyIndexSettings.get(indexRepo)
                                               .get("settings")
                                               .get("index")
                                               .get("mapping")
                                               .get("total_fields")
                                               .get("limit")
                                               .asString();

        assertThat(totalFieldsLimit).isEqualTo("1500");
    }

    @Test
    public void shouldThrowExceptionWhenStaticSettingsAreReAppliedOnExistingIndexOnStartup() throws Exception {
        buildDocs();

        // create the index with default settings
        OpenSearchRestClient client = (OpenSearchRestClient) openSearchService.getClient();
        var indexRepo = openSearchService.getIndexNameForRepository(session.getRepositoryName());
        client.deleteIndex(indexRepo, TIMEOUT_DELETE_SECOND);
        var settingsJson = SearchConfiguration.resource("test-settings.json");
        client.createIndex(indexRepo, settingsJson);
        JsonNode createIndexSettings = getApiResponse(client, indexRepo, "settings");
        String totalFieldsLimit;
        totalFieldsLimit = createIndexSettings.get(indexRepo)
                                              .get("settings")
                                              .get("index")
                                              .get("number_of_shards")
                                              .asString();

        assertThat(totalFieldsLimit).isEqualTo("1");

        // update the index with opensearch static settings
        String staticSettingsJson = "{\"settings\":{\"index\":{\"number_of_shards\":6}}}";
        assertThatExceptionOfType(RepositoryException.class).isThrownBy(
                                                               () -> client.updateIndexDynamicSettings(indexRepo, staticSettingsJson))
                                                       .withMessageContaining("Fail to update index settings");
    }

    private void buildDocs() throws Exception {
        startTransaction();

        DocumentModel folder = session.createDocumentModel("/", "section", SYS_FOLDER);
        folder.create();
        for (int i = 0; i < 5; i++) {
            DocumentModel doc = session.createDocumentModel("/", "testDoc" + i, SYS_FILE);
            doc.setPropertyValue(SYS_TITLE, "TestMe" + i);
            doc.setPropertyValue(SYSFILE_BLOB, new StringBlob("You know for search" + i));
            doc.create();
        }
        session.save();

        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
    }

    protected void startTransaction() {
        if (syncMode) {
            OpenSearchInlineListener.useSyncIndexing.set(Boolean.TRUE);
        }
        if (!TransactionHelper.isTransactionActive()) {
            TransactionHelper.startTransaction();
        }
        commandProcessed = openSearchService.getTotalCommandProcessed();
    }

    private JsonNode getApiResponse(OpenSearchRestClient client, String index, String api) throws Exception {
        Request request = Requests.builder() //
                                  .method("GET").endpoint("/%s/_%s".formatted(index, api)).build();
        try (Response response = client.performRequestWithTracing(request)) {
            return client.getObjectMapper().readTree(response.getBody().get().body());
        }
    }

    /**
     * Wait for async worker completion then wait for indexing completion
     */
    public void waitForCompletion() throws Exception {
        assertThat(asyncTasksService.awaitCompletion(Duration.ofSeconds(20L))).isTrue();
        openSearchService.prepareWaitForIndexing().get(20, TimeUnit.SECONDS);
        openSearchService.refresh();
    }

    // Number of processed command since the startTransaction
    public void assertNumberOfCommandProcessed(int processed) {
        assertEquals(processed, openSearchService.getTotalCommandProcessed() - commandProcessed);
    }

    @AfterEach
    void resetReindexProperty() {
        REINDEX_ON_STARTUP.set(false);
    }
}
