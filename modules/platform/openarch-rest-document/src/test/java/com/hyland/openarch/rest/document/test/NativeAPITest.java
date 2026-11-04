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
package com.hyland.openarch.rest.document.test;

import static com.hyland.openarch.rest.utils.Headers.HXCS_REPOSITORY;
import static org.skyscreamer.jsonassert.JSONCompareMode.NON_EXTENSIBLE;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.ValueMatcher;
import org.skyscreamer.jsonassert.comparator.JSONComparator;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.context.WebApplicationContext;

import com.flipkart.zjsonpatch.Jackson3JsonPatch;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.rest.utils.Versions;
import com.hyland.openarch.runtime.springboot.auth.RepositoryLoginFilter;
import com.hyland.openarch.runtime.springboot.transaction.TransactionFilter;
import com.hyland.openarch.rest.document.test.multipart.MockMultiPartFilePart;

import jakarta.ws.rs.core.Response.Status.Family;
import jakarta.ws.rs.core.Response.StatusType;
import tools.jackson.databind.ObjectMapper;

@Import(NativeAPITestConfiguration.class)
@WebAppConfiguration
@WithMockUser(username = NativeRepositoryTest.ADMIN_USER)
@TestPropertySource(properties = "openarch.runtime.mode=native")
public abstract class NativeAPITest extends NativeRepositoryTest {

    protected static final String REPO_ID = "test";

    protected static final String BAD_REPO_ID = "noSuchRepo";

    protected static final String ROOT_ID = "00000000-0000-0000-0000-000000000000";

    protected static final String ADMIN = ADMIN_USER;

    protected static final String ALT_USER_ID = "ced9ee59-c4d5-4b58-866a-b84cd6cc6fae";

    protected static final String ALT_USER = "testuser4";

    protected static final String ALT_ANOTHER_USER = "testuser3";

    protected static final RepositoryPrincipal ALT_PRINCIPAL = new UserPrincipal(ALT_USER_ID, null, false);

    protected static final ValueMatcher<Object> NON_NULL_MATCHER = ContentTestHelper.NON_NULL_MATCHER;

    protected static final JSONComparator DOC_COMPARATOR = ContentTestHelper.DOCUMENT_COMPARATOR;

    protected static final String PF_00000 = "PF00000";

    protected static final String PROJECT_PF_00000 = "/project/" + PF_00000;

    protected static final String PARAM_VALIDATE_ONLY_TRUE = "?validateOnly=true";

    protected static final String PARAM_VALIDATE_ONLY_FALSE = "?validateOnly=false";

    protected static final String NOT_JSON = "this-is-not-json";

    protected static final StatusType UNPROCESSABLE_ENTITY = new StatusType() {
        @Override
        public int getStatusCode() {
            return 422;
        }

        @Override
        public Family getFamily() {
            return Family.CLIENT_ERROR;
        }

        @Override
        public String getReasonPhrase() {
            return "Unprocessable Entity";
        }
    };

    @Autowired
    protected ObjectMapper mapper;

    protected MockMvc mvc;

    @BeforeEach
    void setUpHttp(WebApplicationContext context, @Autowired RepositoryLoginFilter login,
            @Autowired TransactionFilter transaction) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
                .addFilters(login, transaction).build();
    }

    protected MockHttpServletRequestBuilder getBaseRequestBuilder(HttpMethod method, HttpHeaders headers,
            String path, Object... variables) {
        var builder = request(method, path, variables).headers(headers).with(csrf());
        if (headers.getAccept().isEmpty()) {
            builder.accept(Versions.APP_HXCS_JSON_V1);
        }
        if (headers.getOrEmpty(HXCS_REPOSITORY).isEmpty()) {
            builder.header(HXCS_REPOSITORY, REPO_ID);
        }
        return builder;
    }

    protected ResultActions checkResponse(StatusType expected, HttpMethod method, String repository, String path)
            throws Exception {
        var headers = new HttpHeaders();
        headers.set(HXCS_REPOSITORY, repository);
        return checkResponse(expected, method, headers, path);
    }

    protected ResultActions checkResponse(StatusType expected, HttpMethod method, HttpHeaders headers, String path,
            Object... variables) throws Exception {
        return mvc.perform(getBaseRequestBuilder(method, headers, path, variables))
                .andExpect(status().is(expected.getStatusCode()));
    }

    protected ResultActions checkResponse(StatusType expected, HttpMethod method, String path) throws Exception {
        return checkResponse(expected, method, new HttpHeaders(), path);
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
        return checkResponseWithPayload(expected, method, MediaType.APPLICATION_JSON_VALUE, repository, payload, path);
    }

    protected ResultActions checkResponseWithPayload(StatusType expected, HttpMethod method, String contentType,
            String repository, String payload, String path, Object... variables) throws Exception {
        var headers = new HttpHeaders();
        headers.set(HXCS_REPOSITORY, repository);
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        return checkResponseWithPayload(expected, method, headers, payload, path, variables);
    }

    protected ResultActions checkResponseWithPayload(StatusType expected, HttpMethod method, HttpHeaders headers,
            String payload, String path, Object... variables) throws Exception {
        var builder = getBaseRequestBuilder(method, headers, path, variables);
        if (payload != null) {
            builder.content(payload);
        }
        return mvc.perform(builder).andExpect(status().is(expected.getStatusCode()));
    }

    protected ResultActions checkResponseWithPayloadWithUser(StatusType expected, HttpMethod method, String contentType,
            String repository, String payload, String path, String username, Object... variables) throws Exception {
        var headers = getRepositoryHttpHeaders(repository);
        headers.set(HttpHeaders.CONTENT_TYPE, contentType);
        var builder = getBaseRequestBuilder(method, headers, path, variables).with(user(username));
        if (payload != null) {
            builder.content(payload);
        }
        return mvc.perform(builder).andExpect(status().is(expected.getStatusCode()));
    }

    protected ResultActions checkResponseWithPayload(StatusType expected, HttpMethod method, HttpHeaders headers,
            String path, byte[] payload, Object... variables) throws Exception {
        return mvc.perform(getBaseRequestBuilder(method, headers, path, variables).content(payload))
                .andExpect(status().is(expected.getStatusCode()));
    }

    protected ResultActions checkResponseWithPayloadWithContentTypeMultipartFormData(StatusType expected,
            HttpMethod method, String repository, String payload, String path, MockMultipartFile[] files)
            throws Exception {
        return checkMultipart(expected, method, repository, payload, path, files, MediaType.MULTIPART_FORM_DATA_VALUE);
    }

    protected ResultActions checkResponseWithPayloadForMultipartFormData(StatusType expected, HttpMethod method,
            String repository, String payload, String path, MockMultipartFile[] files) throws Exception {
        return checkMultipart(expected, method, repository, payload, path, files, MediaType.APPLICATION_JSON_VALUE);
    }

    private ResultActions checkMultipart(StatusType expected, HttpMethod method, String repository, String payload,
            String path, MockMultipartFile[] files, String mainContentType) throws Exception {
        var builder = multipart(method, path);
        if (payload != null) {
            builder.part(new MockMultiPartFilePart(
                    new MockMultipartFile("main", "main", mainContentType,
                            payload.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        }
        for (var file : files) {
            builder.part(new MockMultiPartFilePart(file));
        }
        return mvc.perform(builder.header(HXCS_REPOSITORY, repository).with(csrf()))
                .andExpect(status().is(expected.getStatusCode()));
    }

    protected void checkResponseBody(String reference, ResultActions result) throws Exception {
        ContentTestHelper.checkJson(reference, result);
    }

    protected void checkResponseBodyEquals(String expected, ResultActions result) throws Exception {
        JSONAssert.assertEquals(expected, result.andReturn().getResponse().getContentAsString(), NON_EXTENSIBLE);
    }

    protected void checkResponseBodyPatched(String reference, String patch, ResultActions result) throws Exception {
        var expected = mapper.readTree(ContentTestHelper.getReferenceContent(reference));
        var changes = mapper.readTree(ContentTestHelper.getReferenceContent(patch));
        checkResponseBodyEquals(Jackson3JsonPatch.apply(changes, expected).toString(), result);
    }

    protected HttpHeaders getBaseHeaders() {
        return getRepositoryHttpHeaders(REPO_ID);
    }

    protected HttpHeaders getRepositoryHttpHeaders(String repository) {
        var headers = new HttpHeaders();
        headers.set(HXCS_REPOSITORY, repository);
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
