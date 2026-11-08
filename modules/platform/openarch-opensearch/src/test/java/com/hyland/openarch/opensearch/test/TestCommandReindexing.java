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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.time.Duration;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentModelList;
import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobStoreBlobProvider;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistration;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.opensearch.OpenSearchConstants;
import com.hyland.openarch.opensearch.OpenSearchServiceAutoConfiguration;
import com.hyland.openarch.opensearch.SearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.commands.IndexingCommand.Type;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.io.DocumentDTO;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.SearchType;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch._types.query_dsl.QueryBuilders;
import org.opensearch.client.opensearch.core.IndexRequest;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;

import com.hyland.openarch.async.tasks.TaskService;

/**
 * Test servcie declaration as well as basic indexing API
 *
 * @author <a href="mailto:tdelprat@nuxeo.com">Tiry</a>
 */
@Import({ OpenSearchServiceAutoConfiguration.class, SearchIndexingAutoConfiguration.class,
        TestCommandReindexing.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public class TestCommandReindexing extends SpringRepositoryTest {

    private static final String IDX_NAME = "nxutest";

    @Autowired
    protected OpenSearchService oss;

    @Autowired
    protected TaskService asyncTasksService;

    @Autowired
    protected BlobService manager;

    @Autowired
    protected SecurityService security;

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        @Bean
        OpenSearchIndexConfig testSearchIndex() throws IOException {
            return new OpenSearchIndexConfig(IDX_NAME, "test", "doc", false, 1,
                    resource("default-doc-settings.json"), resource("default-doc-dynamic-settings.json"),
                    resource("default-doc-mapping.json"), new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        @Bean
        ContentModelResource opensearchTestSchemas() {
            return new ContentModelResource("opensearch-test:opensearch-test-contrib-schemas.json",
                    SearchConfiguration.class.getResource("/model/opensearch-test-contrib-schemas.json"), false, 100);
        }

        @Bean
        ContentModelResource opensearchTestTypes() {
            return new ContentModelResource("opensearch-test:opensearch-test-contrib-types.json",
                    SearchConfiguration.class.getResource("/model/opensearch-test-contrib-types.json"), false, 200);
        }

        @Bean
        ContentModelResource opensearchTestTypesPatch() {
            return new ContentModelResource("opensearch-test:opensearch-test-contrib-types.patch.json",
                    SearchConfiguration.class.getResource("/model/opensearch-test-contrib-types.patch.json"), true, 300);
        }

        @Bean("openSearchInlineListenerRegistration")
        EventListenerRegistration disabledOpenSearchInlineListener() {
            return new EventListenerRegistration("openSearchInlineListener", 500, Set.of(), (EventListener) event -> {
            }) {
                @Override
                public boolean isEnabled() {
                    return false;
                }
            };
        }

        private static String resource(String name) throws IOException {
            return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
        }
    }

    private int commandProcessed;

    // Number of processed command since the startTransaction
    public void assertNumberOfCommandProcessed(int processed) throws Exception {
        assertEquals(processed, oss.getTotalCommandProcessed() - commandProcessed);
    }

    /**
     * Wait for async worker completion then wait for indexing completion
     */
    public void waitForCompletion() throws Exception {
        assertTrue(asyncTasksService.awaitCompletion(Duration.ofSeconds(20L)));
        oss.prepareWaitForIndexing().get(20, TimeUnit.SECONDS);
        oss.refresh();
    }

    protected void startTransaction() {
        if (!TransactionHelper.isTransactionActive()) {
            TransactionHelper.startTransaction();
        }
        commandProcessed = oss.getTotalCommandProcessed();
    }

    @BeforeEach
    public void setupIndex() throws Exception {
        oss.initIndexes(true);
    }

    @Test
    public void checkIndexing() throws Exception {
        startTransaction();
        DocumentModel doc = session.createDocumentModel("/", "testDoc", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "Testme");
        // disable automatic indexing to control manually the indexing command
        doc.putContextData(OpenSearchConstants.DISABLE_AUTO_INDEXING, Boolean.TRUE);
        doc.create();
        session.save();

        // sync non recursive
        IndexingCommand cmd = new IndexingCommand(doc, Type.INSERT, true, false);
        oss.indexNonRecursive(cmd, false);
        assertNumberOfCommandProcessed(1);

        oss.refresh();
        SearchRequest request = new SearchRequest.Builder().index(IDX_NAME) //
                                                           .searchType(SearchType.DfsQueryThenFetch)
                                                           .from(0)
                                                           .size(60)
                                                           .build();
        SearchResponse<DocumentDTO> searchResponse = oss.getClient().search(request);
        // System.out.println(searchResponse.getHits().getAt(0).sourceAsString());
        assertEquals(1, searchResponse.hits().total().value());

        Query query = QueryBuilders.match().field(SYS_TITLE).query(FieldValue.of("Testme")).build().toQuery();
        request = request.toBuilder().query(query).build();
        searchResponse = oss.getClient().search(request);
        assertEquals(1, searchResponse.hits().total().value());
    }

    @Test
    public void shouldHandleMissingBlob() throws Exception {

        // Create the document with a string blob
        startTransaction();
        DocumentModel doc = session.createDocumentModel("/", "myBlobFile", SYS_FILE);
        doc.putContextData(OpenSearchConstants.DISABLE_AUTO_INDEXING, Boolean.TRUE);
        doc.setPropertyValue(SYS_TITLE, "myBlob");
        Blob fb = Blobs.createBlob("Not worth it", "image/jpeg");
        doc.setPropertyValue(SYSFILE_BLOB, fb);
        doc.create();
        session.save();

        // Remove the binary
        Blob blob = (Blob) doc.getPropertyValue(SYSFILE_BLOB);
        String blobDigest = blob.getDigest();
        BlobProvider bp = manager.getBlobProvider(session.getRepositoryName());
        ((BlobStoreBlobProvider) bp).getStore().deleteBlob(blobDigest);

        IndexingCommand cmd = new IndexingCommand(doc, Type.INSERT, true, false);
        oss.indexNonRecursive(cmd, false);
        assertNumberOfCommandProcessed(1);

        oss.indexNonRecursive(Arrays.asList(cmd, cmd), false);
        assertNumberOfCommandProcessed(3);
    }

    @Test
    public void checkManualAsyncIndexing() throws Exception {
        DocumentModel doc0 = session.createDocumentModel("/", "testNote", "Note");
        doc0.setPropertyValue(SYS_TITLE, "TestNote");
        doc0.create();
        session.save();

        // init index
        IndexingCommand cmd0 = new IndexingCommand(doc0, Type.INSERT, true, false);
        oss.indexNonRecursive(cmd0, false);

        DocumentModel doc = session.createDocumentModel("/", "testDoc", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "TestMe");
        doc.putContextData(OpenSearchConstants.DISABLE_AUTO_INDEXING, Boolean.TRUE);
        doc.create();
        session.save();

        // only one doc should be indexed for now
        SearchRequest request = new SearchRequest.Builder().index(IDX_NAME) //
                                                           .searchType(SearchType.DfsQueryThenFetch)
                                                           .from(0)
                                                           .size(60)
                                                           .build();
        SearchResponse<DocumentDTO> searchResponse = oss.getClient().search(request);
        assertEquals(1, searchResponse.hits().total().value());

        Query query = QueryBuilders.match().field(SYS_TITLE).query(FieldValue.of("TestMe")).build().toQuery();
        request = request.toBuilder().query(query).build();
        searchResponse = oss.getClient().search(request);
        assertEquals(0, searchResponse.hits().total().value());

        // now commit and wait for post commit indexing
        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        startTransaction();
        doc.refresh();

        IndexingCommand cmd = new IndexingCommand(doc, Type.INSERT, false, false);
        oss.runIndexingWorker(Arrays.asList(cmd));
        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        assertNumberOfCommandProcessed(1);

        // both docs are here
        startTransaction();
        query = QueryBuilders.matchAll().build().toQuery();
        request = request.toBuilder().query(query).build();
        searchResponse = oss.getClient().search(request);
        // System.out.println(searchResponse.getHits().getAt(0).sourceAsString());
        assertEquals(2, searchResponse.hits().total().value());
        query = QueryBuilders.match().field(SYS_TITLE).query(FieldValue.of("TestMe")).build().toQuery();
        request = request.toBuilder().query(query).build();
        searchResponse = oss.getClient().search(request);
        assertEquals(1, searchResponse.hits().total().value());
    }

    @Test
    public void shouldDeleteGhostOnlyWhenDocDoesNotExist() throws Exception {
        DocumentModel doc = createIndexedDoc();
        String orphanId = indexOrphanCopy(doc);
        assertEquals(2, countIndexedDocs());

        // the doc exists in the database, it is kept in the index
        oss.indexNonRecursive(IndexingCommand.deleteGhost(doc.getRepositoryName(), doc.getId()), false);
        oss.refresh();
        assertEquals(2, countIndexedDocs());

        // the orphan does not exist in the database, it is deleted from the index
        oss.indexNonRecursive(IndexingCommand.deleteGhost(doc.getRepositoryName(), orphanId), false);
        oss.refresh();
        assertEquals(1, countIndexedDocs());
    }

    @Test
    public void shouldDeleteDocsMissingFromDatabaseWhenQueried() throws Exception {
        DocumentModel doc = createIndexedDoc();
        indexOrphanCopy(doc);
        assertEquals(2, countIndexedDocs());

        startTransaction();
        DocumentModelList docs = oss.query(new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent"));
        assertEquals(1, docs.size());
        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        assertEquals(1, countIndexedDocs());
    }

    private DocumentModel createIndexedDoc() throws Exception {
        startTransaction();
        DocumentModel doc = session.createDocumentModel("/", "testDoc", SYS_FILE);
        doc.create();
        session.save();
        oss.indexNonRecursive(new IndexingCommand(doc, Type.INSERT, true, false), false);
        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        startTransaction();
        return doc;
    }

    /**
     * Indexes a copy of the doc under a random id, so that it only exists in the index.
     */
    private String indexOrphanCopy(DocumentModel doc) {
        String orphanId = UUID.randomUUID().toString();
        oss.getClient().index(IndexRequest.of(b -> b.index(IDX_NAME).id(orphanId).document(new DocumentDTO(doc))));
        oss.refresh();
        return orphanId;
    }

    private long countIndexedDocs() throws Exception {
        SearchRequest request = new SearchRequest.Builder().index(IDX_NAME).build();
        return oss.getClient().search(request).hits().total().value();
    }

}
