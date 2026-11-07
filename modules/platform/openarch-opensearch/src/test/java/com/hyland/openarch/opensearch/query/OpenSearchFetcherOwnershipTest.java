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
package com.hyland.openarch.opensearch.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.DocumentModelListImpl;
import com.hyland.openarch.ecm.core.query.sql.model.Statement;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.opensearch.io.DocumentDTO;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.core.search.TotalHitsRelation;

class OpenSearchFetcherOwnershipTest {

    @Test
    void restrictedSingleRepositoryFetchReusesTheSuppliedSessionWithoutAnotherOwner() {
        var session = session("repo", "doc");
        var builder = new OpenSearchQueryBuilder(session, mock(SecurityService.class));
        var result = builder.getFetcher(response(hit("index", "doc")), Map.of("index", "repo")).fetchDocuments();
        assertThat(result).extracting(DocumentModel::getId).containsExactly("doc");
    }

    @Test
    void crossRepositoryFetchUsesTheSuppliedFacadeAndPreservesHitOrderingForRepeatedDocumentIds() {
        var first = session("first", "same");
        var second = session("second", "same");
        var access = mock(CoreSessionAccess.class);
        when(access.getSession("second")).thenReturn(second);
        var builder = new OpenSearchQueryBuilder(first, mock(SecurityService.class), () -> access);
        var result = builder.getFetcher(response(hit("second-index", "same"), hit("first-index", "same")),
                Map.of("first-index", "first", "second-index", "second")).fetchDocuments();
        assertThat(result).extracting(DocumentModel::getRepositoryName).containsExactly("second", "first");
        verify(access).getSession("second");
        verify(access, never()).getSession("first");
    }

    @Test
    void missingCrossRepositoryOrPrivilegedSessionOwnerFailsInsteadOfUsingCoreInstance() {
        var session = session("repo", "doc");
        var builder = new OpenSearchQueryBuilder(session, mock(SecurityService.class));
        assertThatThrownBy(() -> builder.getFetcher(response(hit("other-index", "doc")),
                Map.of("other-index", "other")).fetchDocuments())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("CoreSessionAccess is required");
        assertThatThrownBy(() -> builder.useUnrestrictedSession(true)
                .getFetcher(response(hit("index", "doc")), Map.of("index", "repo")).fetchDocuments())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("CoreSessionAccess is required");
    }

    @Test
    void unrestrictedFetchAndHitConsumerRunInsideTheSuppliedLoginScopeAndCloseItAfterward() {
        var active = new AtomicBoolean();
        var caller = session("repo", "doc");
        var principal = mock(RepositoryPrincipal.class);
        when(principal.getId()).thenReturn("alice");
        when(caller.getPrincipal()).thenReturn(principal);
        var scoped = session("repo", "doc");
        var factories = mock(CoreSessionService.class);
        var logins = mock(LoginService.class);
        var login = mock(LoginContext.class);
        when(logins.loginSystem("alice")).thenAnswer(invocation -> {
            active.set(true);
            return login;
        });
        doAnswer(invocation -> {
            active.set(false);
            return null;
        }).when(login).close();
        when(factories.createCoreSession(eq("repo"), any())).thenAnswer(invocation -> {
            assertThat(active).isTrue();
            return scoped;
        });
        var documents = documents("repo", "doc");
        when(scoped.query(any(Statement.class), eq(0L), eq(0L), eq(0L))).thenAnswer(invocation -> {
            assertThat(active).isTrue();
            return documents;
        });
        var access = new CoreSessionAccess(() -> factories, () -> logins);
        var consumed = new AtomicBoolean();
        var builder = new OpenSearchQueryBuilder(caller, mock(SecurityService.class), () -> access)
                .useUnrestrictedSession(true).hitDocConsumer((hit, document) -> {
                    assertThat(active).isTrue();
                    consumed.set(true);
                });
        var fetcher = builder.getFetcher(response(hit("index", "doc")), Map.of("index", "repo"));
        assertThat(active).isFalse();
        assertThat(fetcher.fetchDocuments()).hasSize(1);
        assertThat(consumed).isTrue();
        assertThat(active).isFalse();
        verify(login).close();
        verify(caller, never()).query(any(Statement.class), eq(0L), eq(0L), eq(0L));
    }

    @Test
    void failedUnrestrictedFetchClosesTheSuppliedLoginWithoutMaskingTheQueryFailure() {
        var caller = session("repo", "doc");
        var principal = mock(RepositoryPrincipal.class);
        when(principal.getId()).thenReturn("alice");
        when(caller.getPrincipal()).thenReturn(principal);
        var scoped = session("repo", "doc");
        var factories = mock(CoreSessionService.class);
        var logins = mock(LoginService.class);
        var login = mock(LoginContext.class);
        when(logins.loginSystem("alice")).thenReturn(login);
        when(factories.createCoreSession(eq("repo"), any())).thenReturn(scoped);
        var failure = new IllegalStateException("query failed");
        when(scoped.query(any(Statement.class), eq(0L), eq(0L), eq(0L))).thenThrow(failure);
        var access = new CoreSessionAccess(() -> factories, () -> logins);
        var fetcher = new OpenSearchQueryBuilder(caller, mock(SecurityService.class), () -> access)
                .useUnrestrictedSession(true).getFetcher(response(hit("index", "doc")), Map.of("index", "repo"));
        assertThatThrownBy(fetcher::fetchDocuments).isSameAs(failure);
        verify(login).close();
    }

    private CoreSession session(String repository, String id) {
        var session = mock(CoreSession.class);
        when(session.getRepositoryName()).thenReturn(repository);
        var documents = documents(repository, id);
        when(session.query(any(Statement.class), eq(0L), eq(0L), eq(0L))).thenReturn(documents);
        return session;
    }

    private DocumentModelListImpl documents(String repository, String id) {
        var document = mock(DocumentModel.class);
        when(document.getRepositoryName()).thenReturn(repository);
        when(document.getId()).thenReturn(id);
        var documents = new DocumentModelListImpl();
        documents.add(document);
        return documents;
    }

    private Hit<DocumentDTO> hit(String index, String id) {
        return Hit.of(hit -> hit.index(index).id(id));
    }

    @SafeVarargs
    private final SearchResponse<DocumentDTO> response(Hit<DocumentDTO>... hits) {
        return SearchResponse.searchResponseOf(search -> search.took(1).timedOut(false)
                .shards(shards -> shards.total(1).successful(1).failed(0))
                .hits(result -> result.total(total -> total.value(hits.length).relation(TotalHitsRelation.Eq))
                        .hits(List.of(hits))));
    }
}
