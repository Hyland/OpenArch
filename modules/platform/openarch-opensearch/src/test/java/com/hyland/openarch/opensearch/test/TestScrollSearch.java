/*
 * (C) Copyright 2016-2026 Hyland (https://www.hyland.com/).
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentModelList;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.opensearch.NativeOpenSearchAutoConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchScrollResult;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

@Import({ NativeOpenSearchAutoConfiguration.class, NativeSearchIndexingAutoConfiguration.class,
        TestScrollSearch.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public class TestScrollSearch extends NativeRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        private static final String INDEX_NAME = "native-scroll-" + UUID.randomUUID();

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
    SecurityService security;

    @BeforeEach
    public void setupIndex() {
        oss.initIndexes(true);
    }

    @Test
    public void testScroll() throws Exception {
        int nbDocs = 40;
        int pageSize = 20;

        buildAndIndexTree(nbDocs);

        String query = "select * FROM SysContent order by sys_path";
        OpenSearchScrollResult res = oss.scroll(new OpenSearchQueryBuilder(session, security).hxql(query).limit(pageSize), 10000);
        assertNotNull(res);
        assertNotNull(res.getQueryBuilder());
        assertEquals(10000, res.getKeepAlive());
        assertNotNull(res.getScrollId());

        int totalDocCount = 0;
        List<String> docPaths = new ArrayList<>();
        DocumentModelList docs = res.getDocuments();
        while (!docs.isEmpty()) {
            int hitCount = docs.size();
            assertEquals(pageSize, hitCount);
            totalDocCount += hitCount;
            docPaths.addAll(docs.stream().map(DocumentModel::getPathAsString).toList());
            res = oss.scroll(res);
            docs = res.getDocuments();
        }
        assertEquals(nbDocs, totalDocCount);
        assertEquals(session.query(query).stream().map(DocumentModel::getPathAsString).toList(), docPaths);
    }

    protected void buildAndIndexTree(int docCount) throws Exception {
        assertTrue(TransactionHelper.isTransactionActive());
        buildTree(docCount);
        TransactionHelper.commitOrRollbackTransaction();
        waitForCompletion();
        assertTrue(TransactionHelper.startTransaction());
    }

    protected void buildTree(int docCount) {
        String root = "/";
        for (int i = 0; i < docCount; i++) {
            String name = "folder" + i;
            DocumentModel doc = session.createDocumentModel(root, name, SYS_FOLDER);
            doc.setPropertyValue(SYS_TITLE, "Folder" + i);
            doc.create();
        }
        session.save();
    }

    public void waitForCompletion() throws Exception {
        assertTrue(asyncTasksService.awaitCompletion(Duration.ofSeconds(20)));
        assertTrue(oss.prepareWaitForIndexing().get(20, TimeUnit.SECONDS));
        oss.refresh();
    }
}
