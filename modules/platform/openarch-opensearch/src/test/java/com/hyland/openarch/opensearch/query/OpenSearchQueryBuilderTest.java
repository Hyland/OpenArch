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
package com.hyland.openarch.opensearch.query;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_ID;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_TEXT;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_TYPE;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_VECTOR;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_RESIDENCY;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_RESIDENCY_ON_PREM;

import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.query.nxql.SortInfo;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.schema.types.Field;
import com.hyland.openarch.ecm.core.schema.types.ListType;
import com.hyland.openarch.ecm.core.schema.types.SimpleType;
import com.hyland.openarch.ecm.core.schema.types.Type;
import com.hyland.openarch.ecm.core.schema.types.primitives.DateType;
import com.hyland.openarch.ecm.core.schema.types.primitives.StringType;
import org.opensearch.client.json.jackson3.JacksonJsonProvider;
import org.opensearch.client.json.jackson3.JacksonJsonpMapper;
import org.opensearch.client.json.JsonpSerializable;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch._types.query_dsl.QueryBuilders;
import org.opensearch.client.opensearch._types.query_dsl.QueryVariant;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.util.ObjectBuilder;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import jakarta.json.stream.JsonGenerator;

@ExtendWith(MockitoExtension.class)
public class OpenSearchQueryBuilderTest {
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    private static final String EMBEDDING_TYPE = "embedding-type";

    @Mock
    private CoreSession session;

    @Mock
    private SchemaManager schemaManager;

    @Mock
    private HXQLQueryConverter hxqlQueryConverter;

    private OpenSearchQueryBuilder builder;

    @BeforeEach
    public void setup() {
        builder = new OpenSearchQueryBuilder(session, "repositoryName", hxqlQueryConverter, schemaManager);
    }

    @Test
    public void testSetTotalHitsTrackCountFalse() throws Exception {
        int countUpTo = 20;
        builder.trackTotalCountUpTo(countUpTo);
        builder.trackTotalCount(false);
        SearchRequest.Builder request = new SearchRequest.Builder();
        builder.setTotalHits(request);

        // When trackTotalCount is false and we omit countUpTo, the OpenSearch API assigns it with -1.
        assertFalse(request.build().trackTotalHits().enabled());
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 20, Integer.MAX_VALUE })
    public void testSetTotalHitsTrackCountTrue(int countUpTo) {
        builder.trackTotalCountUpTo(countUpTo);
        builder.trackTotalCount(true);
        SearchRequest.Builder request = new SearchRequest.Builder();
        builder.setTotalHits(request);

        assertEquals(countUpTo, request.build().trackTotalHits().count());
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, Integer.MIN_VALUE })
    public void testSetTotalHitsTrackCountUpToBelowZero(int countUpTo) {
        // When setting trackTotalCountUpTo to a value of -1 and below, it should not be applied sp OpenSearch API can
        // provide no limit.
        builder.trackTotalCountUpTo(countUpTo);
        builder.trackTotalCount(true);
        SearchRequest.Builder request = new SearchRequest.Builder();
        builder.setTotalHits(request);

        // When trackTotalCount is true and we omit countUpTo, the OpenSearch API assigns it with Integer.MAX_VALUE.
        assertTrue(request.build().trackTotalHits().enabled());
    }

    @Test
    public void testDontSetTotalHitsTrackCountUpToTotalHitsTrue() {
        builder.trackTotalCount(true);
        SearchRequest.Builder request = new SearchRequest.Builder();
        builder.setTotalHits(request);

        assertTrue(request.build().trackTotalHits().enabled());
    }

    @Test
    public void testDontSetTotalHitsTrackCountUpToTotalHitsFalse() {
        builder.trackTotalCount(false);
        SearchRequest.Builder request = new SearchRequest.Builder();
        builder.setTotalHits(request);

        assertFalse(request.build().trackTotalHits().enabled());
    }

    @Test
    public void testMakeEmptyQuery() {
        Query query = builder.makeQuery();
        assertNull(query, "Expected a null query if no query is supplied");
    }

    @Test
    public void testMakeSelectStarQuery() {
        String nxql = "SELECT * FROM SysContent";
        builder.hxql(nxql);
        Query osQuery = prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        assertEquals(osQuery, query);
    }

    @Test
    public void testMakeSelectFieldQuery() {
        String nxql = "SELECT sys_name FROM SysContent";
        builder.hxql(nxql);
        Query osQuery = prepareBuilderToReturnOSQuery(nxql);
        when(hxqlQueryConverter.getSelectClauseFields(HXQLQueryConverter.parse(nxql))).thenReturn(Map.of("sys_name", StringType.INSTANCE));

        Query query = builder.makeQuery();

        assertEquals(osQuery, query);
        assertEquals(List.of("sys_name"), Arrays.asList(builder.getSelectFields()));
    }

    @Test
    public void testIsEmbeddingQueryTrue() {
        String nxql = "SELECT * FROM SysContent";
        builder.embeddingIdQuery("myEmbeddingId", nxql);
        assertTrue(builder.isEmbeddingQuery());
    }

    @Test
    public void testEmbeddingIdQueryUsesOpenSearchResponseOnly() {
        String nxql = "SELECT * FROM SysContent";

        builder.embeddingIdQuery("myEmbeddingId", nxql);

        assertFalse(builder.returnsDocuments());
        assertFalse(builder.returnsRows());
    }

    @Test
    public void testIsEmbeddingQueryFalse() {
        String nxql = "SELECT * FROM SysContent";
        builder.embeddingIdQuery(null, nxql);
        assertFalse(builder.isEmbeddingQuery());
    }

    @Test
    public void testEmbeddingIdQueryNullKeepsDocumentMaterializationEnabled() {
        String nxql = "SELECT * FROM SysContent";

        builder.embeddingIdQuery(null, nxql);

        assertTrue(builder.returnsDocuments());
        assertFalse(builder.returnsRows());
    }

    @Test
    public void testMakeSelectWithEmbeddingId() {
        String nxql = "SELECT * FROM SysContent";
        String embeddingId = "myEmbeddingId";
        builder.embeddingIdQuery(embeddingId, nxql);
        Query nxqlQuery = prepareBuilderToReturnOSQuery(nxql);

        Query acutalQuery = builder.makeQuery();

        Query expectedEmbeddingIdQuery = QueryBuilders.match()
                                                      .field(EMBEDDING_PROPERTY_ID)
                                                      .query(FieldValue.of(embeddingId))
                                                      .build()
                                                      .toQuery();
        Query expectedQuery = QueryBuilders.bool().filter(expectedEmbeddingIdQuery, nxqlQuery).build().toQuery();

        assertEquals(serialiseQuery(expectedQuery), serialiseQuery(acutalQuery));
    }

    @Test
    public void testMakeSelectWithEmbeddingVector() {
        String nxql = "SELECT * FROM SysContent";
        List<Double> embeddingVector = List.of(0.1, 0.2, 0.3);
        builder.embeddingQuery(EMBEDDING_TYPE, embeddingVector, null, nxql);
        Query nxqlQuery = prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        Query filter = QueryBuilders.bool()
                                    .filter(QueryBuilders.wildcard()
                                                         .field(EMBEDDING_PROPERTY_TYPE)
                                                         .wildcard(EMBEDDING_TYPE)
                                                         .build()
                                                         .toQuery(),
                                            nxqlQuery)
                                    .build()
                                    .toQuery();
        Query expected = QueryBuilders.knn()
                                      .field(EMBEDDING_PROPERTY_VECTOR)
                                      .k(10)
                                      .filter(filter)
                                      .vector(embeddingVector.stream().map(Double::floatValue).toList())
                                      .build()
                                      .toQuery();
        assertEquals(serialiseQuery(expected), serialiseQuery(query));
    }

    @Test
    public void testIsHybridQueryTrue() {
        String nxql = "SELECT * FROM SysContent";
        List<Double> embeddingVector = List.of(0.1, 0.2, 0.3);
        String chunkFtsQuery = "hello world";

        builder.embeddingQuery(EMBEDDING_TYPE, embeddingVector, chunkFtsQuery, nxql);

        assertTrue(builder.isHybridQuery());
    }

    @Test
    public void testEmbeddingVectorQueryUsesOpenSearchResponseOnly() {
        String nxql = "SELECT * FROM SysContent";
        List<Double> embeddingVector = List.of(0.1, 0.2, 0.3);

        builder.embeddingQuery(EMBEDDING_TYPE, embeddingVector, null, nxql);

        assertFalse(builder.returnsDocuments());
        assertFalse(builder.returnsRows());
    }

    @Test
    public void testEmbeddingVectorQueryNullKeepsDocumentMaterializationEnabled() {
        String nxql = "SELECT * FROM SysContent";

        builder.embeddingQuery(EMBEDDING_TYPE, null, null, nxql);

        assertFalse(builder.isEmbeddingQuery());
        assertTrue(builder.returnsDocuments());
        assertFalse(builder.returnsRows());
    }

    @Test
    public void testEmbeddingVectorQueryEmptyListDoesNotTriggerKnn() {
        String nxql = "SELECT * FROM SysContent";

        builder.embeddingQuery(EMBEDDING_TYPE, List.of(), null, nxql);

        assertFalse(builder.isEmbeddingQuery(), "An empty vector should be treated as absent");
        assertTrue(builder.returnsDocuments());
        assertFalse(builder.returnsRows());
    }

    @Test
    public void testEmbeddingQueryEmptyVectorWithChunkFtsUsesFtsOnlyNotKnn() {
        String nxql = "SELECT * FROM SysContent";
        String chunkFtsQuery = "elephant bear";

        builder.embeddingQuery(EMBEDDING_TYPE, List.of(), chunkFtsQuery, nxql);
        prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        assertFalse(builder.isHybridQuery(), "An empty vector must not make the query hybrid/knn");
        String queryJson = serialiseQuery(query);
        assertFalse(queryJson.contains("knn"), "Query must not contain a knn clause when vector is empty");
    }

    @Test
    public void testIsHybridQueryFalseWhenChunkQueryMissing() {
        String nxql = "SELECT * FROM SysContent";
        List<Double> embeddingVector = List.of(0.1, 0.2, 0.3);

        builder.embeddingQuery(EMBEDDING_TYPE, embeddingVector, null, nxql);

        assertFalse(builder.isHybridQuery());
    }

    @Test
    public void testEmbeddingQueryVectorWithBlankChunkFtsIsVectorOnlyNotHybrid() {
        String nxql = "SELECT * FROM SysContent";
        List<Double> embeddingVector = List.of(0.1, 0.2, 0.3);

        builder.embeddingQuery(EMBEDDING_TYPE, embeddingVector, "   ", nxql);
        prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        assertFalse(builder.isHybridQuery(), "A blank chunkFtsQuery must not make the query hybrid");
        assertFalse(query.isHybrid(), "A blank chunkFtsQuery must not produce a hybrid OpenSearch query");
    }

    @Test
    public void testMakeSelectWithHybridEmbeddingQuery() {
        String nxql = "SELECT * FROM SysContent";
        List<Double> embeddingVector = List.of(0.1, 0.2, 0.3);
        String chunkFtsQuery = "hello world";

        builder.embeddingQuery(EMBEDDING_TYPE, embeddingVector, chunkFtsQuery, nxql);
        prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        assertNotNull(query);
        assertTrue(query.isHybrid(), "Expected hybrid OpenSearch query");
    }

    @Test
    public void testFtsOnlyEmbeddingQuery() {
        String nxql = "SELECT * FROM SysContent";
        String chunkFtsQuery = "search terms";

        builder.embeddingQuery(null, null, chunkFtsQuery, nxql);

        assertTrue(builder.isEmbeddingQuery(), "FTS-only should be considered an embedding query");
        assertFalse(builder.isHybridQuery(), "FTS-only is not a hybrid query");
        assertFalse(builder.returnsDocuments(), "Should use OpenSearch-only response mode");
    }

    @Test
    public void testFtsOnlyEmbeddingQueryMakesValidQuery() {
        String nxql = "SELECT * FROM SysContent";
        String chunkFtsQuery = "elephant bear";

        builder.embeddingQuery(EMBEDDING_TYPE, null, chunkFtsQuery, nxql);
        Query nxqlQuery = prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        Query embeddingTypeQuery = QueryBuilders.wildcard()
                                                .field(EMBEDDING_PROPERTY_TYPE)
                                                .wildcard(EMBEDDING_TYPE)
                                                .build()
                                                .toQuery();
        Query residencyFilter = QueryBuilders.bool()
                                             .mustNot(QueryBuilders.term()
                                                                   .field(SYSEMB_RESIDENCY)
                                                                   .value(FieldValue.of(SYSEMB_RESIDENCY_ON_PREM))
                                                                   .build()
                                                                   .toQuery())
                                             .build()
                                             .toQuery();
        Query docFilterQuery = QueryBuilders.bool()
                                            .filter(embeddingTypeQuery,
                                                    QueryBuilders.bool().filter(residencyFilter, nxqlQuery).build().toQuery())
                                            .build()
                                            .toQuery();
        Query matchQuery = QueryBuilders.match()
                                        .field(EMBEDDING_PROPERTY_TEXT)
                                        .query(FieldValue.of(chunkFtsQuery))
                                        .build()
                                        .toQuery();
        Query expectedQuery = QueryBuilders.bool()
                                          .must(matchQuery)
                                          .filter(docFilterQuery)
                                          .build()
                                          .toQuery();

        assertEquals(serialiseQuery(expectedQuery), serialiseQuery(query));
    }

    @Test
    public void testFtsOnlyEmbeddingQueryExcludesOnPremResidency() {
        String nxql = "SELECT * FROM SysContent";
        String chunkFtsQuery = "elephant bear";

        builder.embeddingQuery(null, null, chunkFtsQuery, nxql);
        prepareBuilderToReturnOSQuery(nxql);

        Query query = builder.makeQuery();

        String queryJson = serialiseQuery(query);
        assertTrue(queryJson.contains("must_not"), "FTS-only query should have must_not clause");
        assertTrue(queryJson.contains(SYSEMB_RESIDENCY), "FTS-only query should filter on residency field");
        assertTrue(queryJson.contains(SYSEMB_RESIDENCY_ON_PREM), "FTS-only query should exclude on-prem value");
    }

    @Test
    public void testFtsOnlyWithBlankChunkFtsKeepsDocumentMaterializationEnabled() {
        String nxql = "SELECT * FROM SysContent";

        builder.embeddingQuery(null, null, "  ", nxql);

        assertFalse(builder.isEmbeddingQuery(), "Blank chunkFTS should not trigger embedding query mode");
        assertTrue(builder.returnsDocuments(), "Should keep document materialization enabled");
    }

    @Test
    public void testSortByStringFieldIsCaseInsensitive() {
        mockFieldType("title", StringType.INSTANCE);
        builder.addSort(new SortInfo("title", true));
        builder.addSort(new SortInfo("title", false));

        List<SortOptions> sorts = builder.getSortBuilders();

        String asc = serialiseQuery(sorts.get(0));
        assertTrue(asc.contains("\"_script\""), asc);
        assertTrue(asc.contains("\"order\":\"asc\""), asc);
        assertTrue(asc.contains("\"field\":\"title\""), asc);
        assertTrue(asc.contains("\"asc\":true"), asc);
        assertTrue(asc.contains("\"missing\":\"2\""), asc);
        String desc = serialiseQuery(sorts.get(1));
        assertTrue(desc.contains("\"order\":\"desc\""), desc);
        assertTrue(desc.contains("\"asc\":false"), desc);
        assertTrue(desc.contains("\"missing\":\"0\""), desc);
    }

    @Test
    public void testSortByStringDerivedFieldIsCaseInsensitive() {
        SimpleType clob = mock(SimpleType.class);
        when(clob.getPrimitiveType()).thenReturn(StringType.INSTANCE);
        mockFieldType("note", clob);
        builder.addSort(new SortInfo("note", true));

        String sort = serialiseQuery(builder.getSortBuilders().getFirst());

        assertTrue(sort.contains("\"_script\""), sort);
    }

    @Test
    public void testSortByStringListFieldIsCaseInsensitive() {
        ListType list = mock(ListType.class);
        when(list.getFieldType()).thenReturn(StringType.INSTANCE);
        mockFieldType("subjects", list);
        builder.addSort(new SortInfo("subjects", false));

        String sort = serialiseQuery(builder.getSortBuilders().get(0));

        assertTrue(sort.contains("\"_script\""), sort);
    }

    @Test
    public void testSortByComplexSubFieldIsCaseInsensitive() {
        mockFieldType("sysfile_blob/filename", StringType.INSTANCE);
        builder.addSort(new SortInfo("sysfile_blob.filename", true));

        String sort = serialiseQuery(builder.getSortBuilders().getFirst());

        assertTrue(sort.contains("\"field\":\"sysfile_blob.filename\""), sort);
        assertTrue(sort.contains("\"_script\""), sort);
    }

    @Test
    public void testSortByNonStringFieldUsesFieldSort() {
        mockFieldType("created", DateType.INSTANCE);
        builder.addSort(new SortInfo("created", false));
        builder.addSort(new SortInfo("sys_unknown", true));

        List<SortOptions> sorts = builder.getSortBuilders();

        assertEquals("created", sorts.get(0).field().field());
        assertEquals(SortOrder.Desc, sorts.get(0).field().order());
        assertEquals("sys_unknown", sorts.get(1).field().field());
    }

    private void mockFieldType(String name, Type type) {
        Field field = mock(Field.class);
        when(field.getType()).thenReturn(type);
        when(schemaManager.getField(name)).thenReturn(field);
    }

    private Query prepareBuilderToReturnOSQuery(String nxql) {
        ObjectBuilder esQueryBuilder = mock(ObjectBuilder.class);
        when(hxqlQueryConverter.toESQueryBuilder(HXQLQueryConverter.parse(nxql), session)).thenReturn(esQueryBuilder);
        QueryVariant queryVariant = mock(QueryVariant.class);
        when(esQueryBuilder.build()).thenReturn(queryVariant);
        Query osQuery = mock(Query.class);
        when(queryVariant.toQuery()).thenReturn(osQuery);
        return osQuery;
    }

    private String serialiseQuery(JsonpSerializable query) {
        JacksonJsonpMapper jacksonJsonpMapper = new JacksonJsonpMapper(OBJECT_MAPPER);
        StringWriter writer = new StringWriter();
        JsonGenerator generator = JacksonJsonProvider.provider().createGenerator(writer);
        query.serialize(generator, jacksonJsonpMapper);
        generator.flush();
        return writer.toString();
    }
}
