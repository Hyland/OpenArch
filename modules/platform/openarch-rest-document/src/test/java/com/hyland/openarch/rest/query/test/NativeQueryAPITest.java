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
import static com.hyland.openarch.rest.utils.Headers.HXCS_REPOSITORY;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.runtime.springboot.auth.RepositoryLoginFilter;
import com.hyland.openarch.runtime.springboot.transaction.TransactionFilter;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.rest.document.test.ContentTestHelper;
import com.hyland.openarch.rest.utils.Versions;

import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.Response.StatusType;
import tools.jackson.databind.ObjectMapper;

@Import(NativeQueryAPITestConfiguration.class)
@WebAppConfiguration
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
@WithMockUser(username = NativeRepositoryTest.ADMIN_USER)
public abstract class NativeQueryAPITest extends NativeRepositoryTest implements QueryResponseAssertions {

    protected static final String REPO_ID = "test";

    protected static final String ROOT_ID = "00000000-0000-0000-0000-000000000000";

    protected static final String ADMIN = ADMIN_USER;

    @Autowired
    protected OpenSearchService search;

    @Autowired
    protected ObjectMapper mapper;

    protected MockMvc mvc;

    @BeforeEach
    void setUpQueryHttp(WebApplicationContext context, @Autowired RepositoryLoginFilter login,
            @Autowired TransactionFilter transaction) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
                .addFilters(login, transaction).build();
    }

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
        assertTrue(tasks.awaitCompletion(Duration.ofSeconds(20)), "Native query tasks did not complete");
        assertTrue(search.prepareWaitForIndexing().get(20, TimeUnit.SECONDS));
        search.refresh();
        assertTrue(TransactionHelper.startTransaction());
    }

    protected ResultActions checkResponse(Status expected, String path, HttpMethod method,
            Map<String, Object> parameters) throws Exception {
        var headers = new HttpHeaders();
        headers.setAccept(java.util.List.of(MediaType.APPLICATION_JSON));
        return checkResponse(expected, path, method, headers, parameters);
    }

    protected ResultActions checkResponse(Status expected, String path, HttpMethod method, HttpHeaders headers,
            Map<String, Object> parameters) throws Exception {
        return QueryTestRequests.checkResponse(mvc, mapper, REPO_ID, expected, path, method, headers, parameters);
    }

    protected ResultActions checkResponse(StatusType expected, HttpMethod method, String repository, String path)
            throws Exception {
        return mvc.perform(request(method, path).header(HXCS_REPOSITORY, repository)
                .accept(Versions.APP_HXCS_JSON_V1).with(csrf()))
                .andExpect(status().is(expected.getStatusCode()));
    }

    protected ResultActions checkResponseWithReferencePayload(StatusType expected, String path, HttpMethod method,
            String reference, Object... args) throws Exception {
        String json = ContentTestHelper.getReferenceContent(reference);
        if (args != null && args.length != 0) {
            json = String.format(json, args);
        }
        return checkResponseWithPayload(expected, method, REPO_ID, json, path);
    }

    protected ResultActions checkResponseWithPayload(StatusType expected, HttpMethod method, String repository,
            String payload, String path) throws Exception {
        var builder = request(method, path).header(HXCS_REPOSITORY, repository)
                .accept(Versions.APP_HXCS_JSON_V1).contentType(MediaType.APPLICATION_JSON).with(csrf());
        if (payload != null) {
            builder.content(payload);
        }
        return mvc.perform(builder).andExpect(status().is(expected.getStatusCode()));
    }

    protected void checkResponseBody(String reference, ResultActions result) throws Exception {
        ContentTestHelper.checkJson(reference, result);
    }

    protected HttpHeaders getBaseHeaders() {
        var headers = new HttpHeaders();
        headers.set(HXCS_REPOSITORY, REPO_ID);
        return headers;
    }

    protected HttpHeaders getV1Headers() {
        var headers = getBaseHeaders();
        headers.set(HttpHeaders.ACCEPT, Versions.APP_HXCS_JSON_V1);
        return headers;
    }

    protected HttpHeaders getV0Headers() {
        var headers = getBaseHeaders();
        headers.set(HttpHeaders.ACCEPT, "application/vnd.hxcs.v0+json");
        return headers;
    }
}
