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
package com.hyland.openarch.opensearch.query;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.CIN_SOURCE_ID;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_ID;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_RESIDENCY;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_RESIDENCY_ON_PREM;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_BLOB_REF;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_DOCUMENT_ID;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_ID;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_LOCATION;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_TEXT;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_TYPE;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.EMBEDDING_PROPERTY_VECTOR;
import static com.hyland.openarch.ecm.core.api.EmbeddingConstants.HYBRID_PIPELINE;
import static com.hyland.openarch.opensearch.OpenSearchConstants.OPENSEARCH_SCORE_FIELD;

import com.hyland.openarch.ecm.core.security.SecurityService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.query.nxql.SortInfo;
import com.hyland.openarch.ecm.core.query.sql.model.Statement;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.schema.types.Field;
import com.hyland.openarch.ecm.core.schema.types.ListType;
import com.hyland.openarch.ecm.core.schema.types.SimpleType;
import com.hyland.openarch.ecm.core.schema.types.Type;
import com.hyland.openarch.ecm.core.schema.types.primitives.StringType;
import com.hyland.openarch.opensearch.OpenSearchConstants;
import com.hyland.openarch.opensearch.api.OpenSearchResult;
import com.hyland.openarch.opensearch.fetcher.Fetcher;
import com.hyland.openarch.opensearch.fetcher.VcsFetcher;
import com.hyland.openarch.opensearch.io.DocumentDTO;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch._types.Script;
import org.opensearch.client.opensearch._types.ScriptSortType;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.mapping.FieldType;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch._types.query_dsl.QueryBuilders;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.core.search.TrackHits;
import org.opensearch.client.opensearch.core.search.TrackHits.Builder;

/**
 * OpenSearch query builder.
 *
 * @since 5.9.5
 */
public class OpenSearchQueryBuilder {

    private static final Logger log = LogManager.getLogger(OpenSearchQueryBuilder.class);

    private static final int DEFAULT_LIMIT = 10;

    // Sorts on the lowercased value, without indexing another field. A multivalued field uses its lowest value when
    // ascending and its highest when descending, like a field sort, and the field may be absent from the mapping.
    // A script sort has no "missing" option, so the key itself puts documents without a value last: "1" + value when
    // there is one, otherwise "2" when ascending or "0" when descending. Keys are computed per search, never stored.
    private static final String CASE_INSENSITIVE_SORT_SCRIPT = "if (!doc.containsKey(params.field)"
            + " || doc[params.field].size() == 0) { return params.missing; }"
            + " String best = null;"
            + " for (def value : doc[params.field]) {"
            + "   String lower = value.toLowerCase(Locale.ROOT);"
            + "   if (best == null || (params.asc ? lower.compareTo(best) < 0 : lower.compareTo(best) > 0)) {"
            + "     best = lower;"
            + "   }"
            + " }"
            + " return '1' + best;";

    private final CoreSession session;

    private final List<SortInfo> sortInfos = new ArrayList<>();

    private final String repository;

    private final HXQLQueryConverter hxqlQueryConverter;

    private final SchemaManager schemaManager;

    private final CoreSessionAccess sessions;

    private int limit = DEFAULT_LIMIT;

    private int offset = 0;

    private String hxql;

    private Map<String, Object> parameters = Map.of();

    private Query osQuery;

    private String[] selectFields = { OpenSearchConstants.ID_FIELD };

    private Map<String, Type> selectFieldsAndTypes;

    private boolean returnsDocuments = true;

    private boolean osOnly = false;

    private HitDocConsumer hitDocConsumer;

    protected boolean useUnrestrictedSession;

    private boolean trackTotalCount = true;

    private Integer trackTotalCountUpTo;

    private String embeddingType;

    private List<Double> embeddingVector;

    private String chunkFtsQuery;

    private String embeddingId;

    private List<Object> searchAfter;

    /** Restricted single-repository queries reuse the supplied session without acquiring additional owners. */
    public OpenSearchQueryBuilder(CoreSession coreSession,
            SecurityService security) {
        this(coreSession, security, null);
    }

    public OpenSearchQueryBuilder(CoreSession coreSession,
            SecurityService security,
            CoreSessionAccess sessions) {
        session = coreSession;
        repository = session.getRepositoryName();
        schemaManager = session.getSchemaManager();
        hxqlQueryConverter = new HXQLQueryConverter(schemaManager, security::getSecurityPolicyService);
        this.sessions = sessions;
    }

    /** Used by tests. */
    protected OpenSearchQueryBuilder(CoreSession coreSession, String repositoryName, HXQLQueryConverter hxqlQueryConverter,
            SchemaManager schemaManager) {
        session = coreSession;
        repository = repositoryName;
        this.hxqlQueryConverter = hxqlQueryConverter;
        this.schemaManager = schemaManager;
        sessions = null;
    }

    /**
     * No more than that many documents will be returned. Default to {DEFAULT_LIMIT}. We can
     * not give -1 to this method as the default configuration on ES allows to have a search window of 10000 documents
     * at maximum. This settings could be changed on ES by changing {index.max_result_window}, but it is preferable to
     * use the scan &amp; scroll API.
     */
    public OpenSearchQueryBuilder limit(int limit) {
        // For compatibility only, deprecated since 8.4
        if (limit < 0) {
            limit = Integer.MAX_VALUE;
        }
        this.limit = limit;
        return this;
    }

    /**
     * Says to skip that many documents before beginning to return documents. If both offset and limit appear, then
     * offset documents are skipped before starting to count the limit documents that are returned.
     */
    public OpenSearchQueryBuilder offset(int offset) {
        this.offset = offset;
        return this;
    }

    public OpenSearchQueryBuilder addSort(SortInfo sortInfo) {
        sortInfos.add(sortInfo);
        return this;
    }

    public OpenSearchQueryBuilder addSort(SortInfo[] sortInfos) {
        if (sortInfos != null && sortInfos.length > 0) {
            Collections.addAll(this.sortInfos, sortInfos);
        }
        return this;
    }

    /**
     * Build the query from a HXQL string. You should either use HXQL or esQuery, not both.
     */
    public OpenSearchQueryBuilder hxql(String hxql) {
        this.hxql = hxql;
        osQuery = null;
        return this;
    }

    /**
     * The values for the {@code :name} parameters of the query, bound when it is parsed.
     */
    public OpenSearchQueryBuilder parameters(Map<String, Object> parameters) {
        this.parameters = parameters == null ? Map.of() : parameters;
        osQuery = null;
        return this;
    }

    /**
     * If search results are found, use this SearchHit and DocumentModel consumer on each hit.
     *
     * @since 10.2
     */
    public OpenSearchQueryBuilder hitDocConsumer(HitDocConsumer consumer) {
        hitDocConsumer = consumer;
        return this;
    }

    /**
     * @since 11.1
     */
    public OpenSearchQueryBuilder useUnrestrictedSession(boolean useUnrestrictedSession) {
        this.useUnrestrictedSession = useUnrestrictedSession;
        return this;
    }

    /**
     * If you need to track the total number of hits. You can improve query times by not setting this option (default
     * value is true)
     */
    public OpenSearchQueryBuilder trackTotalCount(boolean trackTotalCount) {
        this.trackTotalCount = trackTotalCount;
        return this;
    }

    /**
     * Set the max value for totalCount
     */
    public OpenSearchQueryBuilder trackTotalCountUpTo(Integer trackTotalCountUpTo) {
        this.trackTotalCountUpTo = trackTotalCountUpTo;
        return this;
    }

    /**
     * Set the search_after values for efficient pagination. When using search_after, the offset parameter is ignored.
     * The values should be the sort values from the last document of the previous page.
     *
     * @param searchAfter list of sort values from the last document
     * @return this builder
     */
    public OpenSearchQueryBuilder searchAfter(List<Object> searchAfter) {
        this.searchAfter = searchAfter;
        return this;
    }

    /**
     * Don't return document model list or rows, only the original OpenSearch response is accessible from
     * {@link OpenSearchResult#getOpenSearchResponse()}
     *
     * @since 7.3
     */
    public OpenSearchQueryBuilder onlyOpenSearchResponse() {
        osOnly = true;
        return this;
    }

    public int getLimit() {
        return limit;
    }

    public int getOffset() {
        return offset;
    }

    public List<SortInfo> getSortInfos() {
        return sortInfos;
    }

    public CoreSession getSession() {
        return session;
    }

    /**
     * Validates a property named directly by an aggregation on this query, which does not reach OpenSearch through
     * the parsed HXQL statement and so is not covered by the checks {@link #makeQuery} applies.
     *
     * @param indexFieldName the property in index (dot-separated) notation
     * @throws com.hyland.openarch.ecm.core.query.QueryParseException if the property may not be aggregated
     * @see HXQLQueryConverter#validateAggregationField
     */
    public void validateAggregationField(String indexFieldName) {
        hxqlQueryConverter.validateAggregationField(indexFieldName, session.getPrincipal());
    }

    /**
     * Get the OpenSearch queryBuilder. Note that it returns only the query part without order or limits, use the
     * udpateRequest to get the full request.
     */
    public Query makeQuery() {
        if (osQuery == null && hxql != null) {
            Statement parsedHxql = HXQLQueryConverter.parse(hxql, parameters);
            osQuery = hxqlQueryConverter.toESQueryBuilder(parsedHxql, session).build().toQuery();
            // the query's own ORDER BY, if it has one, follows whatever sort was set on this builder
            sortInfos.addAll(hxqlQueryConverter.getSortInfo(parsedHxql));
            if (!parsedHxql.getSelectClause().elements().isEmpty()) {
                // an explicit projection means rows of fields rather than documents
                selectFieldsAndTypes = hxqlQueryConverter.getSelectClauseFields(parsedHxql);
                selectFields = selectFieldsAndTypes.keySet().toArray(String[]::new);
                returnsDocuments = false;
            }
            if (isEmbeddingQuery()) {
                log.debug("Embedding Query - Using denormalized embeddings index (NO has_parent join). " +
                                "Details: vector={}, embeddingId={}, embeddingType={}, chunkFtsQuery={}",
                        embeddingVector != null ? "present(" + embeddingVector.size() + " dims)" : "null",
                        embeddingId,
                        embeddingType,
                        chunkFtsQuery);

                Query docFilterQuery = osQuery;
                if (embeddingVector != null) {
                    if (embeddingType != null) {
                        Query embeddingTypeQuery = QueryBuilders.wildcard()
                                                                .field(EMBEDDING_PROPERTY_TYPE)
                                                                .wildcard(embeddingType)
                                                                .build()
                                                                .toQuery();
                        docFilterQuery = QueryBuilders.bool().filter(embeddingTypeQuery, docFilterQuery).build().toQuery();
                    }

                    int k = getOffset() + getLimit();
                    if (trackTotalCount && trackTotalCountUpTo != null && trackTotalCountUpTo > 0) {
                        k = Math.max(k, trackTotalCountUpTo);
                    }
                    Query knnQuery = QueryBuilders.knn()
                                                  .field(EMBEDDING_PROPERTY_VECTOR)
                                                  .k(k)
                                                  .filter(docFilterQuery)
                                                  .vector(embeddingVector.stream().map(Double::floatValue).toList())
                                                  .build()
                                                  .toQuery();

                    if (isHybridQuery()) {
                        log.debug("Building hybrid query (knn + full-text) with k={}", k);
                        Query ftsQuery = QueryBuilders.bool()
                                                      .must(QueryBuilders.match()
                                                                         .field(EMBEDDING_PROPERTY_TEXT)
                                                                         .query(FieldValue.of(chunkFtsQuery))
                                                                         .build()
                                                                         .toQuery())
                                                      .filter(docFilterQuery)
                                                      .build()
                                                      .toQuery();
                        osQuery = QueryBuilders.hybrid()
                                               .paginationDepth(k)
                                               .queries(knnQuery, ftsQuery)
                                               .build()
                                               .toQuery();
                    } else {
                        log.debug("Building vector-only query (knn) with k={}", k);
                        osQuery = knnQuery;
                    }
                } else if (StringUtils.isNotBlank(chunkFtsQuery)) {
                    log.debug("Building FTS-only query for chunkFtsQuery={} (cloud-resident chunks only)", chunkFtsQuery);
                    Query residencyFilter = QueryBuilders.bool()
                                                         .mustNot(QueryBuilders.term()
                                                                               .field(SYSEMB_RESIDENCY)
                                                                               .value(FieldValue.of(SYSEMB_RESIDENCY_ON_PREM))
                                                                               .build()
                                                                               .toQuery())
                                                         .build()
                                                         .toQuery();
                    docFilterQuery = QueryBuilders.bool().filter(residencyFilter, docFilterQuery).build().toQuery();
                    if (embeddingType != null) {
                        Query embeddingTypeQuery = QueryBuilders.wildcard()
                                                                .field(EMBEDDING_PROPERTY_TYPE)
                                                                .wildcard(embeddingType)
                                                                .build()
                                                                .toQuery();
                        docFilterQuery = QueryBuilders.bool().filter(embeddingTypeQuery, docFilterQuery).build().toQuery();
                    }
                    Query ftsQuery = QueryBuilders.bool()
                                                  .must(QueryBuilders.match()
                                                                     .field(EMBEDDING_PROPERTY_TEXT)
                                                                     .query(FieldValue.of(chunkFtsQuery))
                                                                     .build()
                                                                     .toQuery())
                                                  .filter(docFilterQuery)
                                                  .build()
                                                  .toQuery();
                    osQuery = ftsQuery;
                } else {
                    log.debug("Building embedding-id query for embeddingId={}", embeddingId);
                    Query embeddingIdQuery = QueryBuilders.match()
                                                          .field(EMBEDDING_PROPERTY_ID)
                                                          .query(FieldValue.of(embeddingId))
                                                          .build()
                                                          .toQuery();
                    osQuery = QueryBuilders.bool().filter(embeddingIdQuery, docFilterQuery).build().toQuery();
                }

                selectFields = ArrayUtils.addAll(selectFields, EMBEDDING_PROPERTY_ID, EMBEDDING_PROPERTY_DOCUMENT_ID,
                        EMBEDDING_PROPERTY_TYPE, EMBEDDING_PROPERTY_VECTOR, EMBEDDING_PROPERTY_TEXT,
                        EMBEDDING_PROPERTY_LOCATION, EMBEDDING_PROPERTY_BLOB_REF, SYS_ID, SYSEMB_RESIDENCY,
                        CIN_SOURCE_ID);
            }
        }
        return osQuery;
    }

    public List<SortOptions> getSortBuilders() {
        if (sortInfos.isEmpty()) {
            return List.of();
        }
        List<SortOptions> ret = new ArrayList<>();
        for (SortInfo sortInfo : sortInfos) {
            String name = sortInfo.sortColumn();
            SortOrder order = sortInfo.sortAscending() ? SortOrder.Asc : SortOrder.Desc;
            SortOptions sortOptions;
            if (isStringField(name)) {
                sortOptions = caseInsensitiveSort(name, order);
            } else {
                FieldType fieldType = guessFieldType(name);
                sortOptions = SortOptions.of(s -> s.field(f -> f.field(name).order(order).unmappedType(fieldType)));
            }
            ret.add(sortOptions);
        }
        return ret;
    }

    /**
     * Sorts on the lowercased value, because strings are indexed with their case and would otherwise sort in ASCII
     * order. Documents without a value go last in both directions, see {@link #CASE_INSENSITIVE_SORT_SCRIPT}.
     */
    private SortOptions caseInsensitiveSort(String field, SortOrder order) {
        String missing = order == SortOrder.Asc ? "2" : "0";
        Map<String, JsonData> params = Map.of("field", JsonData.of(field), "missing", JsonData.of(missing), "asc",
                JsonData.of(order == SortOrder.Asc));
        Script script = Script.of(s -> s.inline(i -> i.source(CASE_INSENSITIVE_SORT_SCRIPT).params(params)));
        return SortOptions.of(s -> s.script(sc -> sc.type(ScriptSortType.String).order(order).script(script)));
    }

    /** Whether the property is a string, a list of them or a type derived from one; the schema uses slashes. */
    private boolean isStringField(String field) {
        Field schemaField = schemaManager.getField(field.replace('.', '/'));
        if (schemaField == null) {
            return false;
        }
        Type type = schemaField.getType();
        if (type instanceof ListType listType) {
            type = listType.getFieldType();
        }
        return type instanceof SimpleType simpleType && simpleType.getPrimitiveType() instanceof StringType;
    }

    private String schemaFieldType(String field) {
        try {
            return schemaManager.getField(field).getType().getName();
        } catch (NullPointerException e) {
            // probably an internal field without schema
            return null;
        }
    }

    protected FieldType guessFieldType(String field) {
        if (OPENSEARCH_SCORE_FIELD.equals(field)) {
            // this special field should not have an unmappedType
            return null;
        }
        String fieldType = schemaFieldType(field);
        if (fieldType == null) {
            fieldType = "keyword";
        }
        switch (fieldType) {
            case "integer":
            case "long":
            case "boolean":
            case "date":
                break;
            default:
                fieldType = "keyword";
        }
        return FieldType._DESERIALIZER.parse(fieldType);
    }

    /**
     * Ensures that sortBuilders has a unique tiebreaker (_id) for search_after pagination. If the list is empty, _id
     * is used as the sole sort field. Otherwise, if _id or sys_id is not already in the sort list, _id is appended as
     * the last sort field.
     *
     * @param sorts the original list of sort options
     * @return a new list with _id tiebreaker if needed
     */
    protected List<SortOptions> ensureTiebreakerSort(List<SortOptions> sorts) {
        // _id is an OpenSearch meta-field, always present, no unmappedType needed
        SortOptions idSort = SortOptions.of(
                s -> s.field(f -> f.field(OpenSearchConstants.ID_FIELD).order(SortOrder.Asc)));

        if (sorts.isEmpty()) {
            return List.of(idSort);
        }

        boolean hasIdField = sorts.stream().anyMatch(sort -> {
            if (sort.isField()) {
                String fieldName = sort.field().field();
                return SYS_ID.equals(fieldName) || OpenSearchConstants.ID_FIELD.equals(fieldName);
            }
            return false;
        });

        if (hasIdField) {
            return sorts;
        }

        List<SortOptions> newSorts = new ArrayList<>(sorts);
        newSorts.add(idSort);
        return newSorts;
    }

    /*
     * Add the default sort field _id (either default or tiebreaker) to the list.
     * The field was added from {@link #ensureTiebreakerSort}
     */
    public static void addDefaultSortField(List<String> sortFields) {
        sortFields.add(OpenSearchConstants.ID_FIELD);
    }

    public void updateRequest(SearchRequest.Builder request) {
        // Set limits: use search_after for efficient pagination when provided
        if (searchAfter != null && !searchAfter.isEmpty()) {
            // when using search_after, offset is ignored
            request.size(getLimit());
            request.searchAfter(searchAfter.stream().map(FieldValueConverter::toFieldValue).toList());
        } else {
            // offset pagination
            request.from(getOffset()).size(getLimit());
        }
        // build query with security checks
        Query query = makeQuery();
        request.query(query);
        if (query.isHybrid()) {
            request.pipeline(HYBRID_PIPELINE);
        }
        // add sort (with tiebreaker to enable search_after, but not for embedding queries which rely on KNN scoring)
        List<SortOptions> sorts = isEmbeddingQuery() ? getSortBuilders() : ensureTiebreakerSort(getSortBuilders());
        for (SortOptions sortBuilder : sorts) {
            request.sort(sortBuilder);
        }
        // Ask for total hits
        setTotalHits(request);

        // Fields selection
        String[] hxqlFields = getSelectFields();
        List<String> includes = Arrays.stream(hxqlFields) //
                                      .map(hxqlName -> hxqlQueryConverter.getFieldName(hxqlName, null))
                                      .toList();
        request.source(b -> b.filter(fb -> fb.includes(includes)));
    }

    /**
     * Sets the trackTotalHits and TrackTotalHitsUpTo parameters on the supplied SearchRequest.Builder.
     * trackTotalCount values set to < 0 will not be applied and not limit the total count.
     */
    protected void setTotalHits(SearchRequest.Builder request) {
        Builder builder = new TrackHits.Builder();
        builder.enabled(trackTotalCount);
        if (trackTotalCount && trackTotalCountUpTo != null && trackTotalCountUpTo > -1) {
            builder.count(trackTotalCountUpTo);
        }
        request.trackTotalHits(builder.build());
    }

    /**
     * Returns the name of the repository to search, which is the one of the session.
     *
     * @since 6.0
     */
    public String getSearchRepository() {
        return repository;
    }

    /**
     * @since 6.0
     */
    public Fetcher getFetcher(SearchResponse<DocumentDTO> response, Map<String, String> repoNames) {
        return getFetcher(session, response, repoNames);
    }

    protected Fetcher getFetcher(CoreSession session, SearchResponse<DocumentDTO> response, Map<String, String> repoNames) {
        return new VcsFetcher(session, response, repoNames, hitDocConsumer, sessions, useUnrestrictedSession);
    }

    /**
     * @since 7.2
     */
    public String[] getSelectFields() {
        return selectFields;
    }

    /**
     * @since 7.2
     */
    public Map<String, Type> getSelectFieldsAndTypes() {
        return selectFieldsAndTypes;
    }

    public void setSelectFieldsAndTypes(Map<String, Type> selectFieldsAndTypes) {
        this.selectFieldsAndTypes = selectFieldsAndTypes;
    }

    /**
     * @since 7.2
     */
    public boolean returnsDocuments() {
        if (osOnly) {
            return false;
        }
        return returnsDocuments;
    }

    public boolean returnsRows() {
        if (osOnly) {
            return false;
        }
        return !returnsDocuments;
    }

    public OpenSearchQueryBuilder embeddingQuery(String embeddingType, List<Double> vector, String chunkFtsQuery, String hxql) {
        hxql(hxql);
        this.embeddingId = null;
        this.embeddingType = embeddingType;
        // normalize an empty (non-null) vector to null so every downstream `embeddingVector != null` check
        // correctly treats it as absent
        this.embeddingVector = (vector == null || vector.isEmpty()) ? null : vector;
        // normalize a blank chunkFtsQuery to null so isHybridQuery()'s `chunkFtsQuery != null`
        // check correctly treats it as absent (matches isEmbeddingQuery()'s isNotBlank check)
        this.chunkFtsQuery = StringUtils.isNotBlank(chunkFtsQuery) ? chunkFtsQuery : null;
        // Enable OpenSearch-only response mode for actual embedding queries (vector, FTS, or both).
        this.osOnly = this.embeddingVector != null || this.chunkFtsQuery != null;
        return this;
    }

    public OpenSearchQueryBuilder embeddingIdQuery(String embeddingId, String hxql) {
        hxql(hxql);
        this.embeddingVector = null;
        this.chunkFtsQuery = null;
        this.embeddingId = embeddingId;
        // Enable OpenSearch-only response mode only for actual embedding-id queries.
        // Keeping osOnly=false for null embeddingId preserves no-op/reset behavior.
        this.osOnly = embeddingId != null;
        return this;
    }

    /**
     * Consumes both a SearchHit and DocumentModel.
     *
     * @since 10.2
     */
    @FunctionalInterface
    public interface HitDocConsumer extends BiConsumer<Hit<DocumentDTO>, DocumentModel> {

    }

    public boolean isHybridQuery() {
        return embeddingVector != null && chunkFtsQuery != null;
    }

    /**
     * Returns true if this query is an embedding query (vector, hybrid, FTS-only, or embedding ID query).
     * <p>
     * Embedding queries target the embeddings index with denormalized data instead of the main
     * document index. This includes:
     * <ul>
     *   <li>Vector similarity queries (with optional type filter)</li>
     *   <li>Hybrid queries (vector + full-text search)</li>
     *   <li>Full-text search only on chunk text</li>
     *   <li>Embedding ID lookup queries</li>
     * </ul>
     * When this returns true, the query will be routed to the {@code {repository}_embeddings} index
     * and will not use expensive parent-child joins.
     *
     * @return true if this is an embedding query (has vector, FTS terms, or embedding ID), false otherwise
     */
    public boolean isEmbeddingQuery() {
        return embeddingVector != null || embeddingId != null || StringUtils.isNotBlank(chunkFtsQuery);
    }
}
