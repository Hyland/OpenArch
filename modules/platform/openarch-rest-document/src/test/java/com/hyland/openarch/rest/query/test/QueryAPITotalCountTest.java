/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.hyland.openarch.rest.query.QueryAPI.PATH;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.ws.rs.core.Response.Status;

import java.util.Map;
import java.util.HashMap;

import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;

@Tag("useOpenSearch")
public class QueryAPITotalCountTest extends SpringQueryAPITest {

    @BeforeEach
    void setUpQueryDocuments() throws Exception {
        createQueryDocuments();
    }

    private static final String COUNT = "count";

    private static final String DOCUMENTS = "documents";

    private static final String TOTAL_COUNT = "totalCount";

    private static final String TOTAL_COUNT_UP_TO = "trackTotalCountUpTo";

    private static final String TOTAL_COUNT_IS_TRUNC = "totalCountIsTruncated";

    private static final String TRACK_TOTAL_COUNT = "trackTotalCount";

    private static final int DOC_COUNT = 10;

    @Test
    void onlyCreatesRequestedSearchIndexes(@Autowired Map<String, OpenSearchIndexConfig> indexes) {
        assertEquals(Set.of("queryTestIndex"), indexes.keySet());
    }

    protected ResultActions checkResponse(Status expectedStatus, Map<String, Object> parameters) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.ACCEPT, APPLICATION_JSON_VALUE);
        var body = new HashMap<String, Object>(parameters);
        body.put("repositoryId", REPO_ID);
        return mvc.perform(request(HttpMethod.POST, PATH).headers(headers).with(csrf())
                .contentType(APPLICATION_JSON_VALUE).content(mapper.writeValueAsString(body)))
                .andExpect(status().is(expectedStatus.getStatusCode()));
    }

    protected void assertTotalCount(int expectedDocumentCount, Boolean expectedTrackTotalCount,
            Boolean expectedTotalCountTruncated, Long expectedTotalCount, ResultActions response) throws Exception {
        response.andExpectAll(jsonPath(COUNT).value(expectedDocumentCount),
                jsonPath(DOCUMENTS + ".length()", is(expectedDocumentCount)));

        if (expectedTotalCount != null) {
            response.andExpect(jsonPath(TOTAL_COUNT).value(expectedTotalCount));
        } else {
            response.andExpect(jsonPath(TOTAL_COUNT).doesNotExist());
        }

        if (expectedTrackTotalCount != null) {
            response.andExpect(jsonPath(TRACK_TOTAL_COUNT).value(expectedTrackTotalCount));
        } else {
            response.andExpect(jsonPath(TRACK_TOTAL_COUNT).doesNotExist());
        }

        if (expectedTotalCountTruncated != null) {
            response.andExpect(jsonPath(TOTAL_COUNT_IS_TRUNC).value(expectedTotalCountTruncated));
        } else {
            response.andExpect(jsonPath(TOTAL_COUNT_IS_TRUNC).doesNotExist());
        }
    }

    @Test
    void rejectsUnauthenticatedQueryRequests() throws Exception {
        mvc.perform(request(HttpMethod.POST, PATH).with(anonymous()).with(csrf())
                .contentType(APPLICATION_JSON_VALUE).content("{}")).andExpect(status().isUnauthorized());
    }

    @Test
    public void testTotalHitCountFalse() throws Exception {
        var response = checkResponse(Status.OK, Map.of(TRACK_TOTAL_COUNT, false));
        assertTotalCount(DOC_COUNT, false, null, null, response);
    }

    @Test
    public void testTotalHitCountTrueCountUpToSetLargerThanCount() throws Exception {
        var response = checkResponse(Status.OK, Map.of(TRACK_TOTAL_COUNT, true, TOTAL_COUNT_UP_TO, 20));
        assertTotalCount(DOC_COUNT, null, null, 10L, response);
    }

    @Test
    public void testTotalHitCountTrueCountUpToEqualCount() throws Exception {
        var response = checkResponse(Status.OK, Map.of(TRACK_TOTAL_COUNT, true, TOTAL_COUNT_UP_TO, DOC_COUNT));
        assertTotalCount(DOC_COUNT, null, null, 10L, response);
    }

    @Test
    public void testTotalHitCountTrueCountUpToLessThanCount() throws Exception {
        var response = checkResponse(Status.OK, Map.of(TRACK_TOTAL_COUNT, true, TOTAL_COUNT_UP_TO, 5));
        assertTotalCount(DOC_COUNT, null, true, 5L, response);
    }
}
