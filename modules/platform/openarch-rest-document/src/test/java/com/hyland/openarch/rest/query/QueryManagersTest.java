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

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hyland.openarch.ecm.core.api.DocumentModel;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistration;
import com.hyland.openarch.ecm.core.query.QuerySyntax;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.opensearch.api.OpenSearchResult;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.rest.document.DocumentDTO;
import com.hyland.openarch.rest.document.DocumentMapper;
import com.hyland.openarch.rest.query.io.DocumentAdvancedQueryDTO;
import com.hyland.openarch.rest.query.io.DocumentQueryDTO;
import com.hyland.openarch.rest.query.spec.NamedQueryRegistry;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;

import io.dropwizard.metrics5.SharedMetricRegistries;

class QueryManagersTest {

    @Test
    void repositoryAndSearchQueriesUseScopedSessionsSchemaEventsTasksAndMetrics() throws Exception {
        var mapper = mock(DocumentMapper.class);
        when(mapper.documentModelToDocumentDTO(any())).thenAnswer(invocation -> {
            DocumentModel document = invocation.getArgument(0);
            var dto = new DocumentDTO();
            dto.setId(document.getId());
            dto.setName(document.getName());
            return dto;
        });
        var search = mock(OpenSearchService.class);
        var tasks = mock(TaskService.class);
        var received = new ConcurrentLinkedQueue<String>();
        var capture = new EventListenerRegistration("integration-query-audit", 0,
                Set.of("documentQueried", "generic-query"), event -> received.add(event.getName()));
        new ApplicationContextRunner()
                    .withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                            SpringRepositoryTestConfiguration.class, Storage.class,
                            RepositoryQueryManager.class, OpenSearchQueryManager.class, QueryAPI.class)
                    .withBean(DocumentMapper.class, () -> mapper)
                    .withBean(NamedQueryRegistry.class, () -> mock(NamedQueryRegistry.class))
                    .withBean(OpenSearchService.class, () -> search)
                    .withBean(TaskService.class, () -> tasks)
                    .withBean(EventListenerRegistration.class, () -> capture)
                    .withPropertyValues("nuxeo.query.limit=2",
                            "nuxeo.query.max-result-window=3").run(context -> {
                        assertThat(context).hasNotFailed();
                        var sessions = context.getBean(CoreSessionAccess.class);
                        try (var globals = mockStatic(SharedMetricRegistries.class);
                                var login = context.getBean(LoginService.class).loginSystem()) {
                            TransactionHelper.runInTransaction(() -> {
                                var session = sessions.getSession("integration");
                                for (int i = 0; i < 3; i++) {
                                    session.createDocumentModel("/", "query-" + i, "SysFolder").create();
                                }
                                session.save();
                            });
                            var repository = context.getBean(RepositoryQueryManager.class);
                            var indexed = context.getBean(OpenSearchQueryManager.class);
                            var api = context.getBean(QueryAPI.class);
                            when(search.queryAndAggregate(any())).thenAnswer(invocation ->
                                    new OpenSearchResult(sessions.getSession("integration")
                                            .query("SELECT * FROM SysFolder", 2, 0, 100), null));
                            TransactionHelper.runInTransaction(() -> {
                                var basic = new DocumentQueryDTO(null, "SELECT * FROM SysFolder", 20L, 0, List.of());
                                var result = api.getDocumentsByPost(basic, true);
                                assertThat(result.documents()).hasSize(2);
                                assertThat(result.totalCount()).isEqualTo(3);
                                var expr = new DocumentAdvancedQueryDTO("integration", "content.sys_name == \"query-1\"",
                                        QuerySyntax.EXPR, 2L, 0, null, true, null, List.of(), null, null, null);
                                assertThat(repository.getResults(expr).documents()).extracting(DocumentDTO::getName)
                                        .containsExactly("query-1");
                                assertThat(api.getDocumentsByPost(basic, false).documents()).hasSize(2);
                                var outside = new DocumentQueryDTO("integration", "SELECT * FROM SysFolder", 2L, 2, List.of());
                                assertThrows(RepositoryException.class, () -> repository.getResults(outside));
                                assertThat(api.getCoreSession("integration").getRepositoryName()).isEqualTo("integration");
                            });
                            assertThat(received).contains("documentQueried", "generic-query");
                            when(tasks.awaitCompletion(Duration.ofSeconds(5), "fulltextExtractor")).thenReturn(true);
                            when(search.prepareWaitForIndexing()).thenReturn(CompletableFuture.completedFuture(null));
                            when(search.hasEmbeddingsIndex("integration")).thenReturn(true);
                            assertThat(indexed.waitForIndexing("integration", 5, true)).isTrue();
                            verify(search).refreshRepositoryIndex("integration");
                            verify(search).refreshRepositoryEmbeddingsIndex("integration");
                            clearInvocations(search);
                            when(search.hasEmbeddingsIndex("integration")).thenReturn(false);
                            assertThat(indexed.waitForIndexing("integration", 5, true)).isTrue();
                            verify(search).refreshRepositoryIndex("integration");
                            verify(search, never()).refreshRepositoryEmbeddingsIndex("integration");
                            globals.verifyNoInteractions();
                        }
                    });
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new DBSRepositoryConfiguration();
                descriptor.name = "integration";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("integration", "Integration query repository", true, false, factory, new PoolConfiguration());
        }
    }
}
