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

import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_DESCRIPTION;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentModelList;
import com.hyland.openarch.ecm.core.api.PathRef;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.event.config.DocumentEventTasksAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.opensearch.NativeOpenSearchAutoConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

@Import({ NativeOpenSearchAutoConfiguration.class, NativeSearchIndexingAutoConfiguration.class,
        DocumentEventTasksAutoConfiguration.class, TestReindex.SearchConfiguration.class })
@TestPropertySource(properties = { "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}",
        "opensearch.index.bulkMaxSize=4096" })
@ExtendWith(OutputCaptureExtension.class)
public class TestReindex extends NativeRepositoryTest {

    private static final String INDEX_NAME = "native-reindex-" + UUID.randomUUID();

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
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
        OpenSearchIndexConfig testIndex() throws IOException {
            return new OpenSearchIndexConfig(INDEX_NAME, "test", "doc", false, 1,
                    resource("default-doc-settings.json"), resource("default-doc-dynamic-settings.json"),
                    resource("default-doc-mapping.json"), new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static String resource(String name) throws IOException {
            return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
        }
    }

    @Autowired
    OpenSearchService oss;

    @Autowired
    TaskService asyncTasksService;

    @Autowired
    TrashService trashService;

    @Autowired
    SecurityService security;

    @BeforeEach
    void setupIndex() {
        oss.initIndexes(true);
    }

    private void waitForCompletion() throws Exception {
        assertTrue(asyncTasksService.awaitCompletion(Duration.ofSeconds(20)));
        assertTrue(oss.prepareWaitForIndexing().get(20, TimeUnit.SECONDS));
        oss.refresh();
    }

    @Test
    public void shouldReindexDocument() throws Exception {
        buildDocs();

        String nxql = "SELECT * FROM SysContent, SysRelation order by sys_id";
        DocumentModelList coreDocs = session.query(nxql);
        DocumentModelList docs = oss.query(new OpenSearchQueryBuilder(session, security).hxql(nxql).limit(100));

        assertEquals(coreDocs.totalSize(), docs.totalSize());
        assertEquals(getDigest(coreDocs), getDigest(docs));
        oss.initIndexes(true);
        oss.refresh();
        DocumentModelList docs2 = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent"));
        assertEquals(0, docs2.totalSize());
        oss.runReindexingWorker(session.getRepositoryName(), "SELECT * FROM SysContent");
        oss.runReindexingWorker(session.getRepositoryName(), "SELECT * FROM SysRelation");
        waitForCompletion();
        docs2 = oss.query(new OpenSearchQueryBuilder(session, security).hxql(nxql).limit(100));

        assertEquals(getDigest(coreDocs), getDigest(docs2));
    }

    private void buildDocs() throws Exception {
        DocumentModel folder = session.createDocumentModel("/", "section", SYS_FOLDER);
        folder.create();
        for (int i = 0; i < 10; i++) {
            DocumentModel doc = session.createDocumentModel("/", "testDoc" + i, "MyFile");
            doc.setPropertyValue(SYS_TITLE, "TestMe" + i);
            doc.setPropertyValue(SYSFILE_BLOB, new StringBlob("You know for search" + i));
            doc.create();
        }
        session.save();

        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        assertTrue(TransactionHelper.startTransaction());

        for (int i = 0; i < 5; i++) {
            DocumentModel doc = session.getDocument(new PathRef("/testDoc" + i));
            doc.setPropertyValue(SYS_DESCRIPTION, "Description TestMe" + i);
            session.checkIn(doc.getRef());
            if (i % 2 == 0) {
                trashService.trashDocuments(singletonList(doc));
            }
        }
        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        assertTrue(TransactionHelper.startTransaction());
    }

    protected String getDigest(DocumentModelList docs) {
        StringBuilder sb = new StringBuilder();
        for (DocumentModel doc : docs) {
            String nameOrTitle = doc.getName();
            if (nameOrTitle == null || nameOrTitle.isEmpty()) {
                nameOrTitle = (String) doc.getPropertyValue(SYS_TITLE);
            }
            sb.append(doc.getType()).append("  ").append(doc.getId()).append(" ");
            sb.append(nameOrTitle).append("\n");
        }
        return sb.toString();
    }

    @Test
    public void shouldReindexDocumentWithSmallBulkSize(CapturedOutput output) throws Exception {
        shouldReindexDocument();
        assertTrue(output.getAll().contains("Max bulk size reached"), "Expecting warn message");
    }
}
