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
package com.hyland.openarch.opensearch;

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskServiceImpl;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.message.DocumentTask;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.config.DefaultOpenSearchIndexesAutoConfiguration;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;

class OpenSearchServiceTest {

    @Test
    void startupReindexCanSubmitAndWaitForTasksToBeConsumed() throws Exception {
        var processed = new CountDownLatch(1);
        TaskProcessor<DocumentTask> processor = mock();
        when(processor.getName()).thenReturn("startup");
        when(processor.getTaskClass()).thenReturn(DocumentTask.class);
        doAnswer(ignored -> {
            processed.countDown();
            return null;
        }).when(processor).process(any());
        var search = mock(OpenSearchServiceImpl.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(TaskServiceAutoConfiguration.class, KeyValueAutoConfiguration.class);
            context.registerBean(TaskProcessorConfiguration.class, () -> new TaskProcessorConfiguration<>(processor));
            context.registerBean("searchStartupReindex", SmartLifecycle.class,
                    () -> new OpenSearchServiceAutoConfiguration.SpringSearch().searchStartupReindex(search));
            doAnswer(ignored -> {
                var tasks = context.getBean(TaskServiceImpl.class);
                assertThat(tasks.isStarted()).isTrue();
                tasks.submitTask(new DocumentTask("startup", null, null, "doc", null));
                assertThat(processed.await(2, TimeUnit.SECONDS)).isTrue();
                return null;
            }).when(search).reindexOnStartup();
            context.refresh();
            verify(search).reindexOnStartup();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "test.opensearch.endpoint", matches = ".+")
    void serviceBootsRealIndexesAndRetainsDocumentIndexUpdateQueryAndDelete() throws Exception {
        String endpoint = System.getProperty("test.opensearch.endpoint");
        String prefix = "integration-search-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        var tasks = mock(TaskService.class);
        when(tasks.awaitCompletion(any(), any(String[].class))).thenReturn(true);
        try (var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", endpoint)::get).create()) {
            try {
                new ApplicationContextRunner()
                        .withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                        SpringRepositoryTestConfiguration.class, Storage.class)
                        .withConfiguration(AutoConfigurations.of(OpenSearchServiceAutoConfiguration.class,
                                DefaultOpenSearchIndexesAutoConfiguration.class))
                        .withBean(TaskService.class, () -> tasks)
                        .withPropertyValues("opensearch.addressList=" + endpoint,
                                "opensearch.indexName=" + indexes.get(0), "opensearch.vocabularies.indexName=" + indexes.get(1),
                                "opensearch.configuration.indexName=" + indexes.get(2),
                                "opensearch.embeddings.indexName=" + indexes.get(3)).run(context -> {
                            assertThat(context).hasNotFailed();
                            var service = context.getBean(OpenSearchServiceImpl.class);
                            var metrics = context.getBean(MetricRegistry.class);
                            var successful = MetricName.build("hxpr.resilience4j.retry.calls")
                                    .tagged("name", "openSearchApi", "kind", "successful_without_retry");
                            assertThat(metrics.getGauges().get(successful).getValue())
                                    .isInstanceOfSatisfying(Long.class, count -> assertThat(count).isPositive());
                            var security = context.getBean(SecurityService.class);
                            assertThat(service.getIndexNameForRepository("default")).isEqualTo(prefix);
                            var session = context.getBean(CoreSessionAccess.class).getSystemSession("default");
                            var documents = new ArrayList<DocumentModel>();
                            TransactionHelper.runInTransaction(() -> {
                                for (int i = 0; i < 2; i++) {
                                    var document = session.createDocumentModel("/", "search-" + i, "SysFolder");
                                    document.create();
                                    documents.add(document);
                                }
                                session.save();
                            });
                            TransactionHelper.runInTransaction(() -> service.indexNonRecursive(documents.stream()
                                    .map(doc -> new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false))
                                    .toList(), false));
                            service.refreshRepositoryIndex("default");
                            try (var login = context.getBean(LoginService.class).loginSystem()) {
                                TransactionHelper.runInTransaction(() -> {
                                    var query = new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysFolder");
                                    assertThat(service.queryAndAggregate(query).getDocuments()).hasSize(2);
                                });
                            }
                            TransactionHelper.runInTransaction(() -> {
                                var document = session.getDocument(new IdRef(documents.getFirst().getId()));
                                document.setPropertyValue("sys_title", "integration update");
                                session.save();
                                service.indexNonRecursive(List.of(new IndexingCommand(document, IndexingCommand.Type.UPDATE,
                                        false, false)), false);
                            });
                            service.refreshRepositoryIndex("default");
                            TransactionHelper.runInTransaction(() -> {
                                var query = new OpenSearchQueryBuilder(session, security)
                                        .hxql("SELECT * FROM SysFolder WHERE sys_title = 'integration update'");
                                assertThat(service.queryAndAggregate(query).getDocuments()).hasSize(1);
                            });
                            TransactionHelper.runInTransaction(() -> service.indexNonRecursive(List.of(
                                    new IndexingCommand(documents.getLast(), IndexingCommand.Type.DELETE, false, false)), false));
                            service.refreshRepositoryIndex("default");
                            TransactionHelper.runInTransaction(() -> assertThat(service.queryAndAggregate(
                                    new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysFolder")).getDocuments()).hasSize(1));
                            assertThat(service.prepareWaitForIndexing().get(5, TimeUnit.SECONDS)).isTrue();
                        });
            } finally {
                for (String index : indexes) {
                    if (admin.indexExists(index)) {
                        admin.deleteIndex(index, 30);
                    }
                }
            }
        }
    }

    @Test
    void failedStartupClosesOwnedClientAndStopsEvenBeforeWaiterPoolCreation() throws Exception {
        var client = mock(OpenSearchClient.class);
        when(client.waitForYellowStatus(any(), ArgumentMatchers.anyInt()))
                .thenThrow(new IllegalStateException("search unavailable"));
        new ApplicationContextRunner()
                    .withUserConfiguration(ImperativeTransactionAutoConfiguration.class, SpringRepositoryTestConfiguration.class,
                            Storage.class)
                    .withConfiguration(AutoConfigurations.of(OpenSearchServiceAutoConfiguration.class))
                    .withBean("openSearchClientFactory", Supplier.class, () -> (Supplier<OpenSearchClient>) () -> client)
                    .run(context -> assertThat(context).hasFailed());
        verify(client).close();
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new DBSRepositoryConfiguration();
                descriptor.name = "default";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("default", "Integration indexed repository", true, false, factory, new PoolConfiguration());
        }
    }
}
