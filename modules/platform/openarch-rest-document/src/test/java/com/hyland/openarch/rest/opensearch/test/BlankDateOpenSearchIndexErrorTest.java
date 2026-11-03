/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.opensearch.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_PRIMARY_TYPE;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.event.config.DocumentEventTasksAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.opensearch.NativeOpenSearchAutoConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.io.DocumentDTO;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch.core.GetRequest;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;

/*
 * This test checks the default OpenSearch date_detection behavior. A date-formatted value and a blank value in the
 * same field must both remain indexable as strings.
 */
@Tag("useOpenSearch")
@Import({ NativeOpenSearchAutoConfiguration.class, NativeSearchIndexingAutoConfiguration.class,
        DocumentEventTasksAutoConfiguration.class, BlankDateOpenSearchIndexErrorTest.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public class BlankDateOpenSearchIndexErrorTest extends NativeRepositoryTest {

    private static final String TYPE_NAME = "NewType";

    private static final String BLOB_UPLOAD_DATA = "test content";

    private static final String NEW_DATE_FIELD = "NewDateField";

    private static final String OPEN_SEARCH_BLANK_DATE_SCHEMA_PREFIX = "osbd_";

    private static final String REPO_ID = "test";

    private static final int OPENSEARCH_QUERY_MANAGER_TIMEOUT = 20;

    private static final String NEW_DATE_FIELD_VALUE = "2022-01-01";

    @Autowired
    OpenSearchService oss;

    @BeforeEach
    void initializeIndex() {
        oss.initIndexes(true);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        @Bean
        OpenSearchIndexConfig testDocumentIndex(Environment environment) throws IOException {
            return new OpenSearchIndexConfig("nxutest", "test", "doc", false, 1,
                    resource("default-doc-settings.json", environment),
                    resource("default-doc-dynamic-settings.json", environment),
                    resource("default-doc-mapping.json", environment),
                    new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        @Bean
        ContentModelResource blankDateSchemas() {
            return model("open-search-blank-date-error-contrib-schemas.json", false, 100);
        }

        @Bean
        ContentModelResource blankDateDublinCorePatch() {
            return model("test-mydublincore.patch.json", true, 200);
        }

        @Bean
        ContentModelResource blankDateTypes() {
            return model("open-search-blank-date-error-contrib-types.json", false, 300);
        }

        private static String resource(String name, Environment environment) throws IOException {
            String content = new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
            return environment.resolvePlaceholders(content.replace(":=", ":"));
        }

        private static ContentModelResource model(String name, boolean patch, int order) {
            return new ContentModelResource("blank-date-test:" + name,
                    SearchConfiguration.class.getResource("/model/" + name), patch, order);
        }
    }

    @Test
    public void shouldNotFieldBeConvertedToDateWhenDateDetectionIsSetToFalse() throws Exception {
        Blob firstBlob = Blobs.createBlob(BLOB_UPLOAD_DATA, TEXT_PLAIN, UTF_8, "test.txt");
        DocumentModel firstDocument = session.createDocumentModel("/", "FirstDocument", TYPE_NAME);
        firstDocument.setPropertyValue(OPEN_SEARCH_BLANK_DATE_SCHEMA_PREFIX + NEW_DATE_FIELD, NEW_DATE_FIELD_VALUE);
        firstDocument.setPropertyValue(SYSFILE_BLOB, firstBlob);
        firstDocument.create();
        String firstDocumentId = firstDocument.getId();
        session.save();
        commitAndWaitForIndexing();

        DocumentDTO indexedFirstDocument = getIndexedDocument(firstDocumentId);
        assertThat(indexedFirstDocument.getProperties())
                .containsEntry(OPEN_SEARCH_BLANK_DATE_SCHEMA_PREFIX + NEW_DATE_FIELD, NEW_DATE_FIELD_VALUE);
        assertThat(searchTypeDocuments()).containsExactly(firstDocumentId);

        Blob secondBlob = Blobs.createBlob(BLOB_UPLOAD_DATA, TEXT_PLAIN, UTF_8, "test.txt");
        DocumentModel secondDocument = session.createDocumentModel("/", "SecondDocument", TYPE_NAME);
        secondDocument.setPropertyValue(OPEN_SEARCH_BLANK_DATE_SCHEMA_PREFIX + NEW_DATE_FIELD, "");
        secondDocument.setPropertyValue(SYSFILE_BLOB, secondBlob);
        secondDocument.create();
        String secondDocumentId = secondDocument.getId();
        session.save();
        commitAndWaitForIndexing();

        DocumentDTO indexedSecondDocument = getIndexedDocument(secondDocumentId);
        assertThat(indexedSecondDocument.getProperties())
                .containsEntry(OPEN_SEARCH_BLANK_DATE_SCHEMA_PREFIX + NEW_DATE_FIELD, "");
        assertThat(searchTypeDocuments()).containsExactlyInAnyOrder(firstDocumentId, secondDocumentId);
    }

    private DocumentDTO getIndexedDocument(String documentId) throws Exception {
        String index = oss.getIndexNameForRepository(REPO_ID);
        var response = oss.getClient().get(GetRequest.of(builder -> builder.index(index).id(documentId)));
        assertTrue(response.found(), "Expected document " + documentId + " to be indexed");
        return response.source();
    }

    private List<String> searchTypeDocuments() throws IOException {
        String index = oss.getIndexNameForRepository(REPO_ID);
        SearchRequest request = SearchRequest.of(builder -> builder.index(index)
                .query(query -> query.term(term -> term.field(SYS_PRIMARY_TYPE).value(FieldValue.of(TYPE_NAME))))
                .size(100));
        SearchResponse<DocumentDTO> response = oss.getClient().search(request);
        return response.hits().hits().stream().map(hit -> hit.id()).toList();
    }

    private void commitAndWaitForIndexing() throws Exception {
        TransactionHelper.commitOrRollbackTransaction();
        assertTrue(tasks.awaitCompletion(Duration.ofSeconds(OPENSEARCH_QUERY_MANAGER_TIMEOUT)),
                "Timed out waiting for background tasks");
        oss.prepareWaitForIndexing().get(OPENSEARCH_QUERY_MANAGER_TIMEOUT, TimeUnit.SECONDS);
        oss.refresh();
        TransactionHelper.startTransaction();
        session = sessions.getSession(REPO_ID);
    }
}
