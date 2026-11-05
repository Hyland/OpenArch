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
package com.hyland.openarch.rest.query;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_QUERIED;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.Function;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.StopWatch;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.expr.ExprPredicates;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.event.CoreEventConstants;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.ecm.core.event.impl.EventContextImpl;
import com.hyland.openarch.ecm.core.event.impl.query.QueryEvent;
import com.hyland.openarch.rest.document.DocumentDTO;
import com.hyland.openarch.rest.document.DocumentMapper;
import com.hyland.openarch.rest.query.io.DocumentAdvancedQueryDTO;
import com.hyland.openarch.rest.query.io.DocumentNamedQueryDTO;
import com.hyland.openarch.rest.query.io.DocumentQueryDTO;
import com.hyland.openarch.rest.query.io.DocumentQueryResultDTO;
import com.hyland.openarch.rest.query.io.EmbeddingQueryDTO;
import com.hyland.openarch.rest.query.io.EmbeddingQueryResultDTO;
import com.hyland.openarch.rest.query.io.TermsAggregationQueryResultDTO;
import com.hyland.openarch.rest.query.spec.NamedQueryDefinition;
import com.hyland.openarch.rest.query.spec.NamedQueryRegistry;
import com.hyland.openarch.rest.query.spec.QueryAssembler;
import com.hyland.openarch.rest.query.spec.QueryAssembler.AssembledQuery;
import com.hyland.openarch.rest.query.spec.QuerySpecification;
import com.hyland.openarch.rest.LegacyRestDocumentRuntimeServices;
import com.hyland.openarch.common.RuntimeMode;


public abstract class AbstractQueryManager implements QueryManager {

    private final QueryConfig queryConfig;

    private final NamedQueryRegistry namedQueryRegistry;

    private final DocumentMapper translator;

    private final Supplier<EventService> events;

    private final Supplier<TypeService> types;

    private final Supplier<RepositoryManager> repositories;

    private final Function<String, CoreSession> sessions;

    protected AbstractQueryManager(QueryConfig queryConfig, NamedQueryRegistry namedQueryRegistry,
            DocumentMapper translator) {
        this.queryConfig = queryConfig;
        this.namedQueryRegistry = namedQueryRegistry;
        this.translator = translator;
        events = () -> LegacyRestDocumentRuntimeServices.getService(EventService.class);
        types = () -> LegacyRestDocumentRuntimeServices.getService(TypeService.class);
        repositories = () -> LegacyRestDocumentRuntimeServices.getService(RepositoryManager.class);
        sessions = LegacyRestDocumentRuntimeServices::getCoreSession;
    }

    protected AbstractQueryManager(QueryConfig queryConfig, NamedQueryRegistry namedQueryRegistry,
            DocumentMapper translator, ObjectProvider<CoreSessionAccess> sessions,
            ObjectProvider<RepositoryManager> repositories, ObjectProvider<TypeService> types,
            ObjectProvider<EventService> events, Environment environment) {
        this.queryConfig = queryConfig;
        this.namedQueryRegistry = namedQueryRegistry;
        this.translator = translator;
        this.events = () -> getService(events, EventService.class, environment);
        this.types = () -> getService(types, TypeService.class, environment);
        this.repositories = () -> getService(repositories, RepositoryManager.class, environment);
        this.sessions = repository -> {
            var access = sessions.getIfAvailable();
            if (access != null) {
                return access.getSession(repository);
            }
            if (isLegacyMode(environment)) {
                return LegacyRestDocumentRuntimeServices.getCoreSession(repository);
            }
            throw new IllegalStateException("CoreSessionAccess bean is required in native mode");
        };
    }

    protected static <T> T getService(ObjectProvider<T> services, Class<T> serviceType, Environment environment) {
        return services.getIfAvailable(() -> {
            if (isLegacyMode(environment)) {
                return LegacyRestDocumentRuntimeServices.getService(serviceType);
            }
            throw new IllegalStateException(serviceType.getSimpleName() + " bean is required in native mode");
        });
    }

    private static boolean isLegacyMode(Environment environment) {
        return RuntimeMode.isLegacy(environment.getProperty("openarch.runtime.mode"));
    }

    protected String findRepositoryId(String repositoryId) {
        return StringUtils.isBlank(repositoryId) ? repositories.get().getDefaultRepositoryName() : repositoryId;
    }

    protected CoreSession getSession(String repositoryId) {
        return sessions.apply(repositoryId);
    }

    protected QueryConfig getQueryConfig() {
        return queryConfig;
    }

    protected long getLimit(long requestedLimit) {
        long confLimit = getQueryConfig().limit();
        if (confLimit > 0 && requestedLimit > confLimit) {
            return confLimit;
        }
        return requestedLimit;
    }

    protected long getCountUpTo() {
        return queryConfig.countUpTo();
    }

    protected int getTrackTotalCountUpTo(Integer trackTotalCountUpTo) {
        return trackTotalCountUpTo != null ? trackTotalCountUpTo : getQueryConfig().trackTotalCountUpTo();
    }

    protected boolean getTrackTotalCount(Boolean trackTotalCount) {
        return trackTotalCount != null ? trackTotalCount : getQueryConfig().trackTotalCount();
    }

    protected void checkResultWindow(long limit, long offset) {
        long max = getQueryConfig().maxResultWindow();
        if (max > 0 && limit + offset > max) {
            throw new RepositoryException(
                    String.format("Error performing query: limit (%s) + offset (%s) should be <= %s (%s)", limit,
                            offset, max, limit + offset),
                    BAD_REQUEST.value());
        }
    }

    protected QuerySpecification initQuerySpecification(DocumentQueryDTO query) {
        return initQuerySpecification(new DocumentAdvancedQueryDTO(query));
    }

    protected QuerySpecification initQuerySpecification(DocumentAdvancedQueryDTO query) {
        long limit = getLimit(query.limit());
        // only check result window when using offset pagination (not search_after)
        if (StringUtils.isBlank(query.searchAfter())) {
            checkResultWindow(limit, query.offset());
        }
        AssembledQuery assembled = QueryAssembler.assemble(query, DocumentQueryDTO.getSortInfos(query.sort()),
                expr -> ExprPredicates.toPredicate(expr, RepositoryPrincipal.getCurrent(),
                        types.get().getSchemaManager(query.repositoryId())));
        long countUpTo = getCountUpTo();
        int trackTotalCountUpTo = getTrackTotalCountUpTo(query.trackTotalCountUpTo());
        boolean trackTotalCount = getTrackTotalCount(query.trackTotalCount());
        return new QuerySpecification(query, assembled, limit, countUpTo, trackTotalCount, trackTotalCountUpTo);
    }

    protected NamedQueryDefinition getNamedQuery(String name) {
        NamedQueryDefinition def = namedQueryRegistry.getNamedQuery(name);
        if (def == null) {
            throw new RepositoryException("No named query with name " + name, NOT_FOUND.value());
        }
        return def;
    }

    @Override
    public DocumentQueryResultDTO getResults(DocumentQueryDTO query) {
        return getResults(new DocumentAdvancedQueryDTO(query));
    }

    @Override
    public DocumentQueryResultDTO getResults(DocumentNamedQueryDTO namedQuery) {
        StopWatch watch = new StopWatch();
        watch.start();
        DocumentQueryResultDTO result = executeAdvancedQuery(new DocumentAdvancedQueryDTO(namedQuery, getNamedQuery(namedQuery.queryName())));
        watch.stop();
        fireQueryUsageEvent(new QueryEvent(namedQuery.queryName(), result.count(), watch.getTime()));
        return result;
    }

    @Override
    public DocumentQueryResultDTO getResults(DocumentAdvancedQueryDTO query) {
        StopWatch watch = new StopWatch();
        watch.start();
        DocumentQueryResultDTO result = executeAdvancedQuery(query);
        watch.stop();
        fireQueryUsageEvent(new QueryEvent(result.count(), watch.getTime()));
        return result;
    }

    @Override
    public TermsAggregationQueryResultDTO getResults(DocumentQueryDTO query, String termsAggregationsField,
            String searchTerm, int aggregationLimit) {
        StopWatch watch = new StopWatch();
        watch.start();
        TermsAggregationQueryResultDTO result = executeTermsAggregationQuery(query, termsAggregationsField, searchTerm,
                aggregationLimit);
        watch.stop();
        fireQueryUsageEvent(new QueryEvent(result.count(), watch.getTime()));
        return result;
    }

    @Override
    public EmbeddingQueryResultDTO getResults(String repoId, String docId, String embeddingId) {
        StopWatch watch = new StopWatch();
        watch.start();
        EmbeddingQueryResultDTO result = executeEmbeddingQuery(repoId, docId, embeddingId);
        watch.stop();
        fireQueryUsageEvent(new QueryEvent(result.count(), watch.getTime()));
        return result;
    }

    @Override
    public EmbeddingQueryResultDTO getResults(EmbeddingQueryDTO query) {
        StopWatch watch = new StopWatch();
        watch.start();
        EmbeddingQueryResultDTO result = executeEmbeddingQuery(query);
        watch.stop();
        fireQueryUsageEvent(new QueryEvent(result.count(), watch.getTime()));
        return result;
    }

    protected abstract DocumentQueryResultDTO executeAdvancedQuery(DocumentAdvancedQueryDTO query);

    protected abstract EmbeddingQueryResultDTO executeEmbeddingQuery(String repoId, String docId, String embeddingId);

    protected abstract EmbeddingQueryResultDTO executeEmbeddingQuery(EmbeddingQueryDTO query);

    protected abstract TermsAggregationQueryResultDTO executeTermsAggregationQuery(DocumentQueryDTO query,
            String termsAggregationField, String searchTerm, int aggregationLimit);

    protected List<DocumentDTO> translate(List<DocumentModel> docs) {
        if (docs == null) {
            return List.of();
        }
        return docs.stream().map(translator::documentModelToDocumentDTO).toList();
    }

    protected void fireQueryUsageEvent(QueryEvent event) {
        event.fire(events.get());
    }

    protected void fireDocumentQueriedEvent(CoreSession session, DocumentModel documentModel, String queryId) {
        Objects.requireNonNull(queryId);
        RepositoryPrincipal principal = session.getPrincipal();
        EventContextImpl ctx = new DocumentEventContext(session, principal, documentModel);
        ctx.setProperty(CoreEventConstants.REPOSITORY_NAME, session.getRepositoryName());
        ctx.setProperty(CoreEventConstants.RELATED_OBJECT, queryId);
        Event event = ctx.newEvent(DOCUMENT_QUERIED);
        EventService eventService = events.get();
        eventService.fireEvent(event);
    }
}
