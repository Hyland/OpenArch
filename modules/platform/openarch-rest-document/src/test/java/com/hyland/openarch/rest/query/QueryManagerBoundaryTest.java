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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;


import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.rest.document.DocumentMapper;
import com.hyland.openarch.rest.query.spec.NamedQueryRegistry;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.SharedMetricRegistries;

class QueryManagerBoundaryTest {

    @Test
    void receivingQueryContextsOwnTheirSessionsAndMetrics() {
        var runner = new ApplicationContextRunner()

                .withBean(QueryConfig.class, () -> new QueryConfig(null, null, null, null, null))
                .withBean(NamedQueryRegistry.class, () -> mock(NamedQueryRegistry.class))
                .withBean(DocumentMapper.class, () -> mock(DocumentMapper.class))
                .withBean(MetricRegistry.class, MetricRegistry::new)
                .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class))
                .withBean(TypeService.class, () -> mock(TypeService.class))
                .withBean(EventService.class, () -> mock(EventService.class))
                .withBean(OpenSearchService.class, () -> mock(OpenSearchService.class))
                .withBean(TaskService.class, () -> mock(TaskService.class))
                .withBean(SecurityService.class, () -> mock(SecurityService.class))
                .withBean(CoreSessionAccess.class, () -> {
                    var access = mock(CoreSessionAccess.class);
                    when(access.getSession("repository")).thenReturn(mock(CoreSession.class));
                    return access;
                })
                .withBean(RepositoryQueryManager.class)
                .withBean(OpenSearchQueryManager.class)
                .withBean(QueryAPI.class);
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.run(first -> {
                assertThat(first).hasNotFailed();
                var session = first.getBean(CoreSessionAccess.class).getSession("repository");
                assertThat(first.getBean(QueryAPI.class).getCoreSession("repository")).isSameAs(session);
                assertThat(first.getBean(RepositoryQueryManager.class).getSession("repository")).isSameAs(session);
                assertThat(first.getBean(OpenSearchQueryManager.class).getSession("repository")).isSameAs(session);
                var name = MetricName.build("nuxeo.opensearch.embedding.omitted-onprem-chunks");
                var counter = first.getBean(MetricRegistry.class).counter(name);
                counter.inc();
                runner.run(second -> {
                    assertThat(second).hasNotFailed();
                    assertThat(second.getBean(QueryAPI.class).getCoreSession("repository")).isNotSameAs(session);
                    var secondCounter = second.getBean(MetricRegistry.class).counter(name);
                    assertThat(secondCounter).isNotSameAs(counter);
                    assertThat(secondCounter.getCount()).isZero();
                });
                assertThat(counter.getCount()).isEqualTo(1);
            });
            shared.verifyNoInteractions();
        }
    }

    @Test
    void queryManagerRequiresContextOwnedSessionAccess() {
        new ApplicationContextRunner().withBean(RepositoryQueryManager.class)
                .withBean(QueryConfig.class, () -> new QueryConfig(null, null, null, null, null))
                .withBean(NamedQueryRegistry.class, () -> mock(NamedQueryRegistry.class))
                .withBean(DocumentMapper.class, () -> mock(DocumentMapper.class))
                .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class))
                .withBean(TypeService.class, () -> mock(TypeService.class))
                .withBean(EventService.class, () -> mock(EventService.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("CoreSessionAccess"));
    }

    @Test
    void queryApiRequiresContextOwnedSessionAccess() {
        new ApplicationContextRunner().withBean(QueryAPI.class)
                .withBean(OpenSearchQueryManager.class, () -> mock(OpenSearchQueryManager.class))
                .withBean(RepositoryQueryManager.class, () -> mock(RepositoryQueryManager.class))
                .withBean(NamedQueryRegistry.class, () -> mock(NamedQueryRegistry.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("CoreSessionAccess"));
    }

    @Test
    void openSearchManagerRequiresContextOwnedMetrics() {
        try (var sharedMetrics = mockStatic(SharedMetricRegistries.class)) {
            new ApplicationContextRunner()
                    .withBean(QueryConfig.class, () -> new QueryConfig(null, null, null, null, null))
                    .withBean(NamedQueryRegistry.class, () -> mock(NamedQueryRegistry.class))
                    .withBean(DocumentMapper.class, () -> mock(DocumentMapper.class))
                    .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                    .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class))
                    .withBean(TypeService.class, () -> mock(TypeService.class))
                    .withBean(EventService.class, () -> mock(EventService.class))
                    .withBean(OpenSearchService.class, () -> mock(OpenSearchService.class))
                    .withBean(TaskService.class, () -> mock(TaskService.class))
                    .withBean(SecurityService.class, () -> mock(SecurityService.class))
                    .withBean(OpenSearchQueryManager.class)
                    .run(context -> assertThat(context).hasFailed()
                            .getFailure().hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                            .hasMessageContaining("MetricRegistry"));
            sharedMetrics.verifyNoInteractions();
        }
    }
}
