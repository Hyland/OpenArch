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

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.runtime.springboot.auth.RepositoryLoginFilter;
import com.hyland.openarch.runtime.springboot.transaction.TransactionFilter;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import tools.jackson.databind.ObjectMapper;

@Import(NativeQueryAPITestConfiguration.class)
@WebAppConfiguration
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public abstract class NativeQueryAPITest extends NativeRepositoryTest {

    protected static final String REPO_ID = "test";

    @Autowired
    protected OpenSearchService search;

    @Autowired
    protected ObjectMapper mapper;

    protected MockMvc mvc;

    @BeforeEach
    void setUpQueryHttp(WebApplicationContext context, @Autowired RepositoryLoginFilter login,
            @Autowired TransactionFilter transaction) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
                .defaultRequest(get("/").with(user(ADMIN_USER))).addFilters(login, transaction).build();
    }

    protected void createQueryDocuments() throws Exception {
        for (int i = 0; i < 10; i++) {
            var document = session.createDocumentModel("/", "doc" + i, "SysFile");
            document.setPropertyValue("sys_title", "File" + i);
            document.setPropertyValue("mydc_source", "Source " + i);
            document.setPropertyValue("mydc_nature", "Nature" + i % 2);
            document.setPropertyValue("mydc_coverage", "Coverage" + i % 3);
            var blob = new StringBlob("x".repeat(1024 * i));
            blob.setFilename("file" + i + ".txt");
            document.setPropertyValue("sysfile_blob", blob);
            document.create();
        }
        session.save();
        commitAndWaitForIndexing();
    }

    protected void commitAndWaitForIndexing() throws Exception {
        TransactionHelper.commitOrRollbackTransaction();
        assertTrue(tasks.awaitCompletion(Duration.ofSeconds(20)), "Native query tasks did not complete");
        assertTrue(search.prepareWaitForIndexing().get(20, TimeUnit.SECONDS));
        search.refresh();
        assertTrue(TransactionHelper.startTransaction());
    }
}
