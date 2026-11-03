/*
 * (C) Copyright 2021-2026 Hyland (https://www.hyland.com/).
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

import static com.hyland.openarch.rest.utils.Headers.HXCS_REPOSITORY;

import java.util.Map;

import jakarta.ws.rs.core.Response.Status;
import com.hyland.openarch.rest.document.ObjectMapperConfiguration;
import com.hyland.openarch.rest.document.test.AbstractAPITest;
import com.hyland.openarch.rest.exception.RepositoryExceptionController;
import com.hyland.openarch.rest.utils.Versions;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

@Import({ RepositoryExceptionController.class, ObjectMapperConfiguration.class })
public abstract class AbstractQueryAPITest extends AbstractAPITest implements QueryResponseAssertions {

    protected ResultActions checkResponse(Status expectedStatus, String path, HttpMethod method, HttpHeaders headers,
            Map<String, Object> queryParameters) throws Exception {
        return QueryTestRequests.checkResponse(mvc, mapper, REPO_ID, expectedStatus, path, method, headers,
                queryParameters);
    }

    protected ResultActions checkResponse(Status expectedStatus, String path, HttpMethod method,
            Map<String, Object> queryParameters) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        return checkResponse(expectedStatus, path, method, headers, queryParameters);
    }

    protected HttpHeaders getBaseHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HXCS_REPOSITORY, REPO_ID);
        return headers;
    }

    protected HttpHeaders getV1Headers() {
        HttpHeaders headers = getBaseHeaders();
        headers.add(HttpHeaders.ACCEPT, Versions.APP_HXCS_JSON_V1);
        return headers;
    }

    protected HttpHeaders getV0Headers() {
        HttpHeaders headers = getBaseHeaders();
        headers.add(HttpHeaders.ACCEPT, "application/vnd.hxcs.v0+json");
        return headers;
    }
}
