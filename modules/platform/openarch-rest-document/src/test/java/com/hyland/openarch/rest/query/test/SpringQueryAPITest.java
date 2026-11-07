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

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.rest.document.test.APITest;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import jakarta.ws.rs.core.Response.Status;

@Import(SpringQueryAPITestConfiguration.class)
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
public abstract class SpringQueryAPITest extends APITest implements QueryResponseAssertions {

    @Autowired
    protected OpenSearchService search;

    protected void createQueryDocuments() throws Exception {
        for (int i = 0; i < 10; i++) {
            queryDocument(i).create();
            // Keep sys_modified distinct for mostRecent sorting.
            Thread.sleep(10);
        }
        session.save();
        commitAndWaitForIndexing();
    }

    protected DocumentModel queryDocument(int index) {
        var document = session.createDocumentModel("/", "doc" + index, "SysFile");
        document.setPropertyValue("sys_title", "File" + index);
        document.setPropertyValue("mydc_source", "Source " + index);
        document.setPropertyValue("mydc_nature", "Nature" + index % 2);
        document.setPropertyValue("mydc_coverage", "Coverage" + index % 3);
        var blob = new StringBlob("x".repeat(1024 * index));
        blob.setFilename("file" + index + ".txt");
        document.setPropertyValue("sysfile_blob", blob);
        return document;
    }

    protected void commitAndWaitForIndexing() throws Exception {
        TransactionHelper.commitOrRollbackTransaction();
        assertTrue(tasks.awaitCompletion(Duration.ofSeconds(20)), "Integration query tasks did not complete");
        assertTrue(search.prepareWaitForIndexing().get(20, TimeUnit.SECONDS));
        search.refresh();
        assertTrue(TransactionHelper.startTransaction());
    }

    protected ResultActions checkResponse(Status expected, String path, HttpMethod method,
            Map<String, Object> parameters) throws Exception {
        var headers = new HttpHeaders();
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        return checkResponse(expected, path, method, headers, parameters);
    }

    protected ResultActions checkResponse(Status expected, String path, HttpMethod method, HttpHeaders headers,
            Map<String, Object> parameters) throws Exception {
        return QueryTestRequests.checkResponse(mvc, mapper, REPO_ID, expected, path, method, headers, parameters);
    }

}
