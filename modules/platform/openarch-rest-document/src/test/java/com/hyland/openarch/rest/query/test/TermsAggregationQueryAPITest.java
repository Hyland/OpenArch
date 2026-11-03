/*
 * (C) Copyright 2025-2026 Hyland (https://www.hyland.com/).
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

import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.OK;
import static jakarta.ws.rs.core.Response.Status.UNAUTHORIZED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static com.hyland.openarch.rest.query.QueryAPI.PATH;
import static org.springframework.http.HttpMethod.POST;

import java.io.IOException;
import java.util.Map;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import jakarta.ws.rs.core.Response;
import org.json.JSONException;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.SecurityConstants;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.query.QuerySyntax;
import com.hyland.openarch.rest.document.test.ContentTestHelper;
import com.hyland.openarch.rest.query.OpenSearchQueryManager;
import com.hyland.openarch.rest.query.io.DocumentQueryDTO;
import com.hyland.openarch.rest.query.io.TermsAggregationQueryResultDTO;
import org.skyscreamer.jsonassert.JSONAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.ResultActions;

@Tag("useOpenSearch")
@Import({ NativeQueryDocumentModelConfiguration.class, TermsAggregationQueryAPITest.ModelConfiguration.class })
@Disabled("Temporarily disabled due to limit behavior change")
public class TermsAggregationQueryAPITest extends NativeQueryAPITest {

    static final String STRING_LIST_PROP_PATH = "any_obj.myStringList";

    static final String BOOLEAN_PROP_PATH = "any_obj.myBoolean";

    @TestConfiguration(proxyBeanMethods = false)
    static class ModelConfiguration {
        @Bean
        ContentModelResource aggregationTypes() {
            return new ContentModelResource("aggregation-types",
                    getClass().getResource("/model/query-aggregation-types.patch.json"), true, 1000);
        }
    }

    @BeforeEach
    void createDocuments() throws Exception {
        var values = List.of(
                List.of("objectId", "sourceId", "createdAt", "modifiedAt", "createdBy"),
                List.of("objectId", "sourceId", "sourceTimestamp", "cm:description"),
                List.of("sourceId", "modifiedBy", "modifiedAt"),
                List.of("objectId", "createdAt", "createdBy", "ALLOW_ACCESS"),
                List.of("sourceTimestamp", "cm:description", "modifiedBy", "ALLOW_ACCESS"),
                List.of("objectId", "sourceId", "createdAt"), List.of("modifiedAt", "modifiedBy", "ALLOW_ACCESS"),
                List.of("objectId", "sourceTimestamp", "cm:description"),
                List.of("sourceId", "createdBy", "ALLOW_ACCESS"), List.of("objectId", "modifiedAt", "modifiedBy"));
        for (int i = 0; i < values.size(); i++) {
            var doc = session.createDocumentModel("/", "aggdoc" + i, "MyFile");
            doc.setPropertyValue("sys_title", "AggFile" + i);
            doc.setPropertyValue("any_obj", Map.of("myStringList", values.get(i), "myBoolean", i % 2 == 0));
            doc.setPropertyValue("sys_description", "source-" + i % 3);
            var blob = new StringBlob("aggregation test content " + i);
            blob.setFilename("aggfile" + i + ".txt");
            doc.setPropertyValue("sysfile_blob", blob);
            if (i == 2) {
                var acl = doc.getLocalACL();
                acl.add(ACE.builder().user("ced9ee59-c4d5-4b58-866a-b84cd6cc6fae")
                        .permission(SecurityConstants.READ).build());
                doc.setACL(acl, true);
            }
            doc.create();
        }
        session.save();
        commitAndWaitForIndexing();
    }

    protected static final String API_PATH = PATH + "/termsAggregation";

    protected static final int DEFAULT_LIMIT = 10;

    static final String DEFAULT_HXQL_QUERY = "SELECT * FROM SysContent";

    static final String JSON_PAYLOAD = """
             {
               "termsAggregationProperty": "%s",
               "limit": "%s",
               "searchTerm": %s,
               "query": {
                 "limit": 0,
                 "offset": 0,
                 "query": "%s",
                 "repositoryId": "%s",
                 "trackTotalCount": true,
                 "trackTotalCountUpTo": -1
               }
             }
            """;

    static final String JSON_PAYLOAD_WITH_SYNTAX = """
             {
               "termsAggregationProperty": "%s",
               "limit": "%s",
               "searchTerm": %s,
               "query": {
                 "limit": 0,
                 "offset": 0,
                 "query": "%s",
                 "syntax": "%s",
                 "repositoryId": "%s",
                 "trackTotalCount": true,
                 "trackTotalCountUpTo": -1
               }
             }
            """;

    @Autowired
    OpenSearchQueryManager openSearchQueryManager;

    static Stream<Arguments> searchExpressionTestCases() {
        return Stream.of(Arguments.of("", "rest/terms_aggregation_query_res_empty_search.json"),
                Arguments.of(null, "rest/terms_aggregation_query_res_empty_search.json"),
                Arguments.of("*", "rest/terms_aggregation_query_res_empty_search.json"),
                Arguments.of("**", "rest/terms_aggregation_query_res_empty_search.json"),
                Arguments.of("objectId", "rest/terms_aggregation_query_res_search_objectId.json"),
                Arguments.of("ID", "rest/terms_aggregation_query_res_search_ID.json"),
                Arguments.of("*ow", "rest/terms_aggregation_query_res_search_wildcard_ow.json"),
                Arguments.of(":*", "rest/terms_aggregation_query_res_search_colon_wildcard.json"),
                Arguments.of("mo*ed", "rest/terms_aggregation_query_res_search_mo_wildcard_ed.json"));
    }

    static Stream<Arguments> hxqlQueries() {
        return Stream.of(
                Arguments.of("SELECT * FROM SysContent WHERE sys_description='source-1'",
                        "rest/terms_aggregation_query_res_source_1.json"),
                Arguments.of("SELECT * FROM SysContent WHERE sys_description='source-2'",
                        "rest/terms_aggregation_query_res_source_2.json"),
                Arguments.of("SELECT * FROM SysContent WHERE sys_description='source-unknown'",
                        "rest/terms_aggregation_query_res_source_unknown.json"));
    }

    protected ResultActions checkTermsAggregationResponse(Response.StatusType expectedStatus, String propertyField,
            String searchTerm, int aggregationLimit, String hxqlQuery) throws Exception {
        String searchString = searchTerm == null ? null : '"' + searchTerm + '"';
        String payload = JSON_PAYLOAD.formatted(propertyField, aggregationLimit, searchString, hxqlQuery, REPO_ID);
        return checkResponseWithPayload(expectedStatus, POST, REPO_ID, payload, API_PATH);
    }

    /** Same, with the documents to aggregate over filtered by a query in the given syntax. */
    protected ResultActions checkTermsAggregationResponse(Response.StatusType expectedStatus, String propertyField,
            String searchTerm, int aggregationLimit, String query, String syntax) throws Exception {
        String searchString = searchTerm == null ? null : '"' + searchTerm + '"';
        String payload = JSON_PAYLOAD_WITH_SYNTAX.formatted(propertyField, aggregationLimit, searchString, query,
                syntax, REPO_ID);
        return checkResponseWithPayload(expectedStatus, POST, REPO_ID, payload, API_PATH);
    }

    protected ResultActions checkTermsAggregationResponse(Response.StatusType expectedStatus, String propertyField,
            String searchTerm, int aggregationLimit) throws Exception {
        return checkTermsAggregationResponse(expectedStatus, propertyField, searchTerm, aggregationLimit,
                DEFAULT_HXQL_QUERY);
    }

    protected ResultActions checkTermsAggregationResponse(String propertyField, String searchTerm, int aggregationLimit,
            String hxqlQuery) throws Exception {
        return checkTermsAggregationResponse(OK, propertyField, searchTerm, aggregationLimit, hxqlQuery);

    }

    protected ResultActions checkTermsAggregationResponse(String propertyField, String searchTerm, int aggregationLimit)
            throws Exception {
        return checkTermsAggregationResponse(propertyField, searchTerm, aggregationLimit, DEFAULT_HXQL_QUERY);
    }

    protected void checkResultAgainstJson(TermsAggregationQueryResultDTO result, String expectedFilePath)
            throws IOException, JSONException {
        String expected = ContentTestHelper.getReferenceContent(expectedFilePath);
        String actual = mapper.writeValueAsString(result);
        JSONAssert.assertEquals(expected, actual, true);
    }

    @Nested
    class RestAPITests {

        @Test
        @WithAnonymousUser
        void testQueryUnauthorized() throws Exception {
            checkResponse(UNAUTHORIZED, API_PATH, POST, Map.of());
        }

        @Test
        @WithMockUser(username = "ced9ee59-c4d5-4b58-866a-b84cd6cc6fae")
        void testQueryWithAltUser() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, "so", DEFAULT_LIMIT);
            checkResponseBody("rest/terms_aggregation_query_res_alt_user.json", result);
        }

        @Test
        void testBasicTermsAggregationQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, "so", DEFAULT_LIMIT);
            checkResponseBody("rest/terms_aggregation_query_res_basic.json", result);
        }

        @Test
        void testEmptySearchExpressionQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, "", DEFAULT_LIMIT);
            checkResponseBody("rest/terms_aggregation_query_res_empty_search.json", result);
        }

        @Test
        void testNullSearchExpressionQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, null, DEFAULT_LIMIT);
            checkResponseBody("rest/terms_aggregation_query_res_empty_search.json", result);
        }

        @Test
        void testZeroLimitQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, null, 0);
            checkResponseBody("rest/terms_aggregation_query_res_empty_search.json", result);
        }

        @Test
        void testNegativeLimitQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, null, -1);
            checkResponseBody("rest/terms_aggregation_query_res_empty_search.json", result);
        }

        @Test
        void testInvalidPropertyFieldQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse("invalid_field", null, DEFAULT_LIMIT);
            assertNotNull(result);
            checkResponseBody("rest/terms_aggregation_query_res_empty.json", result);
        }

        @Test
        void testInvalidHxlSyntaxQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(BAD_REQUEST, "anything", null, DEFAULT_LIMIT,
                    "SELECT * FROM some bad syntax");
            assertNotNull(result);
            ContentTestHelper.checkErrorResponse(BAD_REQUEST, Pattern.compile(
                    "Query: SELECT \\* FROM some bad syntax, At position 1:19 mismatched input 'bad' expecting .*"),
                    result);
        }

        @Test
        void testNonStringPropertyFieldQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(BAD_REQUEST, BOOLEAN_PROP_PATH, null, DEFAULT_LIMIT);
            assertNotNull(result);
            ContentTestHelper.checkErrorResponse(BAD_REQUEST, Pattern.compile(
                    "Error performing OpenSearch query: Can only use wildcard queries on keyword and text fields - not on \\[any_obj.myBoolean] which is of type \\[boolean]"),
                    result);
        }

        @Test
        void testNonStringPropertyWithSearchTermQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(BAD_REQUEST, BOOLEAN_PROP_PATH, "thatshouldnotwork",
                    DEFAULT_LIMIT);
            assertNotNull(result);
            ContentTestHelper.checkErrorResponse(BAD_REQUEST, Pattern.compile(
                    "Error performing OpenSearch query: Can only use wildcard queries on keyword and text fields - not on \\[any_obj.myBoolean] which is of type \\[boolean]"),
                    result);
        }

        @ParameterizedTest
        @MethodSource("com.hyland.openarch.rest.query.test.TermsAggregationQueryAPITest#searchExpressionTestCases")
        void testSearchExpressionVariants(String searchTerm, String expectedJsonPath) throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, searchTerm, DEFAULT_LIMIT);
            checkResponseBody(expectedJsonPath, result);
        }

        @ParameterizedTest
        @MethodSource("com.hyland.openarch.rest.query.test.TermsAggregationQueryAPITest#hxqlQueries")
        void testHxqlFilteredQueries(String query, String expectedJsonPath) throws Exception {
            ResultActions results = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, "so", DEFAULT_LIMIT, query);
            checkResponseBody(expectedJsonPath, results);
        }

        /** The documents to aggregate over can be filtered with an expression instead of HXQL. */
        @Test
        void testExprFilteredQuery() throws Exception {
            ResultActions results = checkTermsAggregationResponse(OK, STRING_LIST_PROP_PATH, "so", DEFAULT_LIMIT,
                    "content.sys_description == \\\"source-1\\\"", QuerySyntax.EXPR_VALUE);
            checkResponseBody("rest/terms_aggregation_query_res_expr_source_1.json", results);
        }

        @Test
        void testHighLimitQuery() throws Exception {
            ResultActions result = checkTermsAggregationResponse(STRING_LIST_PROP_PATH, "so", 100);
            checkResponseBody("rest/terms_aggregation_query_res_high_limit.json", result);
        }
    }

    @Nested
    class QueryManagerTests {

        @Test
        void testBasicQuery() throws Exception {
            assertNotNull(openSearchQueryManager);
            DocumentQueryDTO query = new DocumentQueryDTO(REPO_ID, null, 1L, 0, true, -1, null);
            TermsAggregationQueryResultDTO result = openSearchQueryManager.getResults(query, STRING_LIST_PROP_PATH,
                    "so", DEFAULT_LIMIT);

            assertNotNull(result);
            assertEquals(REPO_ID, result.repositoryId());
            checkResultAgainstJson(result, "rest/terms_aggregation_query_res_basic.json");
        }

        @ParameterizedTest
        @MethodSource("com.hyland.openarch.rest.query.test.TermsAggregationQueryAPITest#searchExpressionTestCases")
        void testSearchExpressionVariants(String searchTerm, String expectedJsonPath) throws Exception {
            DocumentQueryDTO query = new DocumentQueryDTO(REPO_ID, null, 1L, 0, true, -1, null);
            TermsAggregationQueryResultDTO result = openSearchQueryManager.getResults(query, STRING_LIST_PROP_PATH,
                    searchTerm, DEFAULT_LIMIT);

            assertNotNull(result);
            assertEquals(REPO_ID, result.repositoryId());
            checkResultAgainstJson(result, expectedJsonPath);
        }

        @ParameterizedTest
        @MethodSource("com.hyland.openarch.rest.query.test.TermsAggregationQueryAPITest#hxqlQueries")
        void testHxqlFilteredQueries(String query, String expectedJsonPath) throws Exception {
            DocumentQueryDTO documentQuery = new DocumentQueryDTO(REPO_ID, query, 1L, 0, true, -1, null);
            TermsAggregationQueryResultDTO result = openSearchQueryManager.getResults(documentQuery,
                    STRING_LIST_PROP_PATH, "so", DEFAULT_LIMIT);

            assertNotNull(result);
            assertEquals(REPO_ID, result.repositoryId());
            checkResultAgainstJson(result, expectedJsonPath);
        }

        @Test
        void testHighLimit() throws Exception {
            DocumentQueryDTO query = new DocumentQueryDTO(REPO_ID, null, 1L, 0, true, -1, null);
            TermsAggregationQueryResultDTO result = openSearchQueryManager.getResults(query, STRING_LIST_PROP_PATH,
                    "so", 100);

            assertNotNull(result);
            assertEquals(REPO_ID, result.repositoryId());
            checkResultAgainstJson(result, "rest/terms_aggregation_query_res_high_limit.json");
        }
    }
}
