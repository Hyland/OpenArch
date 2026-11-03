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

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_ID;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_MODIFIED;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_DOCUMENT_ID;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_ID;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_SCORE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.skyscreamer.jsonassert.JSONCompareMode.NON_EXTENSIBLE;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONException;
import org.skyscreamer.jsonassert.ArrayValueMatcher;
import org.skyscreamer.jsonassert.Customization;
import org.skyscreamer.jsonassert.ValueMatcher;
import org.skyscreamer.jsonassert.comparator.CustomComparator;
import org.skyscreamer.jsonassert.comparator.JSONComparator;
import org.springframework.test.web.servlet.ResultActions;

import com.hyland.openarch.rest.document.test.ContentTestHelper;
import com.hyland.openarch.rest.query.io.DocumentQueryResultDTO;

public interface QueryResponseAssertions {

    String NEXT_SEARCH_AFTER = "nextSearchAfter";

    ValueMatcher<Object> QUERY_NON_NULL_MATCHER = (a, b) -> a != null && b != null;

    JSONComparator RESULT_COMPATOR = new CustomComparator(NON_EXTENSIBLE,
            getDocumentCustomization("documents"), getEmbeddingCustomization("embeddings"),
            new Customization(NEXT_SEARCH_AFTER, QUERY_NON_NULL_MATCHER));

    static List<Customization> getNotNullCustomizations(String arrayPath, List<String> properties) {
        return properties.stream()
                         .map(p -> new Customization("%s[*].%s".formatted(arrayPath, p), QUERY_NON_NULL_MATCHER))
                         .toList();
    }

    static List<Customization> getDoubleCustomizations(String arrayPath, List<String> fields, double tolerance) {
        ValueMatcher<Object> matcher = (a, b) -> Math.abs((Double) a - (Double) b) < tolerance;
        return fields.stream()
                     .map(field -> new Customization("%s[*].%s".formatted(arrayPath, field), matcher))
                     .toList();
    }

    static Customization getDocumentCustomization(String arrayPath) {
        var customizations = getNotNullCustomizations(arrayPath, List.of(SYS_ID, SYS_CREATED, SYS_MODIFIED));
        return new Customization(arrayPath, new ArrayValueMatcher<>(
                new CustomComparator(NON_EXTENSIBLE, customizations.toArray(new Customization[0]))));
    }

    static Customization getEmbeddingCustomization(String arrayPath) {
        var customizations = new ArrayList<>(
                getNotNullCustomizations(arrayPath, List.of(EMBEDDING_PROPERTY_ID, EMBEDDING_PROPERTY_DOCUMENT_ID)));
        customizations.addAll(getDoubleCustomizations(arrayPath, List.of(EMBEDDING_PROPERTY_SCORE), 0.0001));
        return new Customization(arrayPath, new ArrayValueMatcher<>(
                new CustomComparator(NON_EXTENSIBLE, customizations.toArray(new Customization[0]))));
    }

    default void checkQueryResponseBody(String expectedFilePath, ResultActions result, Object... args)
            throws IOException, JSONException {
        ContentTestHelper.checkJson(expectedFilePath, result, RESULT_COMPATOR, args);
    }

    default void checkResult(DocumentQueryResultDTO actual, String repositoryId, String query, Long limit,
            long offset, long count, Long totalCount) {
        assertEquals(repositoryId, actual.repositoryId());
        assertEquals(query, actual.query());
        assertEquals(limit, actual.limit());
        assertEquals(offset, actual.offset());
        assertEquals(count, actual.count());
        assertEquals(totalCount, actual.totalCount());
    }

    default void checkResultDocument(DocumentQueryResultDTO actual, int docIndex, String title) {
        assertNotNull(actual);
        assertNotNull(actual.documents());
        assertEquals(title, actual.documents().get(docIndex).getTitle());
    }
}
