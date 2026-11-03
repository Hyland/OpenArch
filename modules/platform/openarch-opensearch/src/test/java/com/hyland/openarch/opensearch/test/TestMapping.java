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
import static org.junit.jupiter.api.Assertions.fail;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_DESCRIPTION;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.opensearch.NativeOpenSearchAutoConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentModelList;

@Import({ NativeOpenSearchAutoConfiguration.class, NativeSearchIndexingAutoConfiguration.class,
        TestMapping.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public class TestMapping extends NativeRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {
        @Bean
        OpenSearchIndexConfig testSearchIndex() throws IOException {
            return new OpenSearchIndexConfig("nxutest", "test", "doc", false, 1,
                    resource("default-doc-settings.json"), resource("default-doc-dynamic-settings.json"),
                    resource("ngram-mapping.json"), new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static String resource(String name) throws IOException {
            return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
        }
    }

    @Autowired
    protected OpenSearchService oss;

    @Autowired
    protected SecurityService security;

    private int commandProcessed;

    private void nextTransactionWithWait() throws Exception {
        nextTransactionWithWaitAssertNumberOfCommandProcessed(-1);
    }

    private void nextTransactionWithWaitAssertNumberOfCommandProcessed(int n) throws Exception {
        session.save();
        TransactionHelper.commitOrRollbackTransaction();
        waitForIndexing();
        if (n >= 0) {
            assertNumberOfCommandProcessed(n);
        }
        startTransaction();
    }

    public void assertNumberOfCommandProcessed(int processed) {
        assertEquals(processed, oss.getTotalCommandProcessed() - commandProcessed);
    }

    /** Wait for indexing and refresh the index. */
    public void waitForIndexing() throws Exception {
        oss.prepareWaitForIndexing().get(20, TimeUnit.SECONDS);
        oss.refresh();
    }

    public void startTransaction() {
        if (!TransactionHelper.isTransactionActive()) {
            TransactionHelper.startTransaction();
        }
        commandProcessed = oss.getTotalCommandProcessed();
    }

    @BeforeEach
    public void setUpMapping() {
        oss.initIndexes(true);
    }

    @Test
    public void testIlikeSearch() throws Exception {
        startTransaction();
        DocumentModel doc = session.createDocumentModel("/", "testDoc1", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "upper case");
        doc.setPropertyValue(SYS_DESCRIPTION, "UPPER CASE DESC");
        doc.create();

        doc = session.createDocumentModel("/", "testDoc2", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "Mixed Case");
        doc.setPropertyValue(SYS_DESCRIPTION, "MiXeD cAsE dEsC");
        doc.create();

        doc = session.createDocumentModel("/", "testDoc3", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "lower case");
        doc.setPropertyValue(SYS_DESCRIPTION, "lower case desc");
        doc.create();

        nextTransactionWithWaitAssertNumberOfCommandProcessed(3);

        DocumentModelList ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_description ILIKE '%Case%'"));
        assertEquals(3, ret.totalSize());

        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_description ILIKE 'Upper%'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_description ILIKE 'mixED case desc'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_fulltext.sys_title LIKE 'case%'"));
        assertEquals(3, ret.totalSize());
        ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_fulltext.sys_title LIKE 'Case%'"));
        assertEquals(3, ret.totalSize());

        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_description LIKE '%Case%'"));
        assertEquals(0, ret.totalSize());
        try {
            oss.query(new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_description LIKE 'Upper%'"));
            fail("phrase prefix on keyword should raise error on Open 7.x");
        } catch (RepositoryException e) {
            assertEquals(
                    "Error performing OpenSearch query: failed to create query: Can only use phrase prefix queries on text fields - not on [sys_description] which is of type [keyword]",
                    e.getMessage());
        }
        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_fulltext.sys_description LIKE '%Case%'"));
        assertEquals(3, ret.totalSize());
        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_fulltext.sys_description LIKE 'Upper%'"));
        assertEquals(1, ret.totalSize());
        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_fulltext.sys_description LIKE 'UPPER%'"));
        assertEquals(1, ret.totalSize());

        assertEquals(1, ret.totalSize());
    }

    @Test
    public void testFulltextAnalyzer() throws Exception {
        startTransaction();
        DocumentModel doc = session.createDocumentModel("/", "testDoc1", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "new-york.jpg");
        doc.create();

        doc = session.createDocumentModel("/", "testDoc2", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "York.jpg");
        doc.create();

        doc = session.createDocumentModel("/", "testDoc3", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "foo_jpg");
        doc.create();

        nextTransactionWithWait();

        DocumentModelList ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'new-york.jpg'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'new york jpg'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'new-york'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'york new'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql(
                "SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'york -new-york'"));
        assertEquals(1, ret.totalSize());
        assertEquals("testDoc2", ret.get(0).getName());

        ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'NewYork'"));
        assertEquals(1, ret.totalSize());

        ret = oss.query(new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_fulltext.sys_title = 'jpg'"));
        assertEquals(3, ret.totalSize());
    }

    @Test
    public void testNgramSearch() throws Exception {
        startTransaction();
        DocumentModel doc = session.createDocumentModel("/", "testDoc1", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "FooBar12 test");
        doc.create();

        doc = session.createDocumentModel("/", "testDoc2", SYS_FILE);
        doc.setPropertyValue(SYS_TITLE, "foobar42");
        doc.create();

        nextTransactionWithWait();

        DocumentModelList ret = oss.query(
                new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysContent WHERE sys_title ILIKE '%Oba%'"));
        assertEquals(2, ret.totalSize());
    }
}
