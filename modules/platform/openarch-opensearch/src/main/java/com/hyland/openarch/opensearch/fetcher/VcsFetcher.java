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
package com.hyland.openarch.opensearch.fetcher;

import static java.util.stream.Collectors.toMap;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_ID;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_CONTENT;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.impl.DocumentModelListImpl;
import com.hyland.openarch.ecm.core.query.sql.model.FromClause;
import com.hyland.openarch.ecm.core.query.sql.model.Predicates;
import com.hyland.openarch.ecm.core.query.sql.model.SelectClause;
import com.hyland.openarch.ecm.core.query.sql.model.Statement;
import com.hyland.openarch.ecm.core.query.sql.model.WhereClause;
import com.hyland.openarch.opensearch.io.DocumentDTO;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder.HitDocConsumer;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.search.Hit;

/**
 * @since 6.0
 */
public class VcsFetcher extends Fetcher {

    private static final int CHUNK_SIZE = 100;

    protected final HitDocConsumer hitDocConsumer;

    private final CoreSessionAccess sessions;

    private final boolean unrestricted;

    public VcsFetcher(CoreSession session, SearchResponse<DocumentDTO> response, Map<String, String> repoNames,
            HitDocConsumer hitDocConsumer, CoreSessionAccess sessions, boolean unrestricted) {
        super(session, response, repoNames);
        this.hitDocConsumer = hitDocConsumer;
        this.sessions = sessions;
        this.unrestricted = unrestricted;
    }

    @Override
    public DocumentModelListImpl fetchDocuments() {
        return unrestricted ? sessionAccess().doPrivilegedResult(getSession(), this::fetchDocuments)
                : fetchDocuments(getSession());
    }

    private CoreSessionAccess sessionAccess() {
        if (sessions == null) {
            throw new IllegalStateException("CoreSessionAccess is required for cross-repository or unrestricted fetching");
        }
        return sessions;
    }

    private DocumentModelListImpl fetchDocuments(CoreSession currentSession) {
        Map<String, List<Hit<DocumentDTO>>> repoHits = getHitsPerRepository();
        List<DocumentModel> docs = fetchFromVcs(repoHits, currentSession);
        sortResults(docs);
        DocumentModelListImpl ret = new DocumentModelListImpl(docs.size());
        if (!docs.isEmpty()) {
            ret.addAll(docs);
        }
        return ret;
    }

    protected List<DocumentModel> fetchFromVcs(Map<String, List<Hit<DocumentDTO>>> repoHits,
            CoreSession currentSession) {
        List<DocumentModel> docs = new ArrayList<>();
        String openSessionRepository = currentSession.getRepositoryName();
        repoHits.forEach((repo, hits) -> {
            CoreSession session;
            if (openSessionRepository.equals(repo)) {
                session = currentSession;
            } else {
                session = sessionAccess().getSession(repo);
            }
            docs.addAll(fetchFromVcs(hits, session));
        });
        return docs;
    }

    private Map<String, List<Hit<DocumentDTO>>> getHitsPerRepository() {
        Map<String, List<Hit<DocumentDTO>>> ret = new HashMap<>();
        for (Hit<DocumentDTO> hit : getResponse().hits().hits()) {
            String repoName = getRepoForIndex(hit.index());
            List<Hit<DocumentDTO>> hits = ret.computeIfAbsent(repoName, k -> new ArrayList<>());
            hits.add(hit);
        }
        return ret;
    }

    private List<DocumentModel> fetchFromVcs(List<Hit<DocumentDTO>> hits, CoreSession session) {
        List<DocumentModel> ret = null;
        int size = hits.size();
        int start = 0;
        int end = Math.min(CHUNK_SIZE, size);
        boolean done = false;
        while (!done) {
            List<Hit<DocumentDTO>> subHits = hits.subList(start, end);
            Map<String, Hit<DocumentDTO>> idToHit = subHits.stream().collect(toMap(Hit::id, h -> h));
            List<DocumentModel> docs = fetchFromVcsChunk(subHits, session);
            if (hitDocConsumer != null) {
                docs.forEach(doc -> hitDocConsumer.accept(idToHit.get(doc.getId()), doc));
            }
            if (ret == null) {
                ret = docs;
            } else {
                ret.addAll(docs);
            }
            if (end >= size) {
                done = true;
            } else {
                start = end;
                end = Math.min(start + CHUNK_SIZE, size);
            }
        }
        return ret;
    }

    private List<DocumentModel> fetchFromVcsChunk(List<Hit<DocumentDTO>> hits, CoreSession session) {
        List<String> ids = hits.stream().map(Hit::id).toList();
        Statement statement = new Statement(new SelectClause(), new FromClause(List.of(SYS_CONTENT)),
                new WhereClause(Predicates.in(SYS_ID, ids)));
        return session.query(statement, 0, 0, 0);
    }

    private void sortResults(List<DocumentModel> docs) {
        final List<String> ids = new ArrayList<>();
        for (Hit<DocumentDTO> hit : getResponse().hits().hits()) {
            ids.add(getRepoForIndex(hit.index()) + hit.id());
        }

        docs.sort(new Comparator<DocumentModel>() {
            @Override
            public int compare(DocumentModel a, DocumentModel b) {
                return ids.indexOf(a.getRepositoryName() + a.getId()) - ids.indexOf(b.getRepositoryName() + b.getId());
            }
        });

    }

}
