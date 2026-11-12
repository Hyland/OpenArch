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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.ArgumentMatchers.anyList;

import com.hyland.openarch.async.tasks.message.ScrollerTask;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.async.tasks.TaskProcessor;
import com.hyland.openarch.async.tasks.TaskRunner;
import com.hyland.openarch.async.tasks.TaskRunnerFactory;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.mem.MemTaskRunner;
import com.hyland.openarch.async.tasks.message.Task;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.config.DefaultOpenSearchIndexesAutoConfiguration;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class SearchIndexingTest {

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(ImperativeTransactionAutoConfiguration.class, SpringRepositoryTestConfiguration.class,
                        OpenSearchServiceTest.Storage.class)
                .withConfiguration(AutoConfigurations.of(SearchIndexingAutoConfiguration.class));
    }

    @Test
    void afterCommitBuffersRemainSeparateAcrossContextsAndRollbackDropsCommands() {
        var first = mock(OpenSearchService.class);
        var second = mock(OpenSearchService.class);
        runner().withBean(OpenSearchService.class, () -> first).run(left ->
                runner().withBean(OpenSearchService.class, () -> second).run(right -> {
                        assertThat(left).hasNotFailed();
                        assertThat(right).hasNotFailed();
                        TransactionHelper.runInTransaction(() -> {
                            left.getBean(CoreSessionAccess.class).getSystemSession("default")
                                    .createDocumentModel("/", "first", "SysFolder").create();
                            right.getBean(CoreSessionAccess.class).getSystemSession("default")
                                    .createDocumentModel("/", "second", "SysFolder").create();
                            left.getBean(CoreSessionAccess.class).getSystemSession("default").save();
                            right.getBean(CoreSessionAccess.class).getSystemSession("default").save();
                            // Preserve the legacy request flag's ability to switch commands already stacked.
                            OpenSearchInlineListener.useSyncIndexing.set(true);
                        });
                        ArgumentCaptor<List<IndexingCommand>> commands = ArgumentCaptor.captor();
                        verify(first).runIndexingWorker(commands.capture());
                        assertThat(commands.getValue()).hasSize(1).allMatch(IndexingCommand::isSync);
                        String firstId = commands.getValue().getFirst().getTargetDocumentId();
                        verify(second).runIndexingWorker(commands.capture());
                        assertThat(commands.getValue()).hasSize(1).allMatch(IndexingCommand::isSync);
                        assertThat(commands.getValue().getFirst().getTargetDocumentId()).isNotEqualTo(firstId);
                        clearInvocations(first, second);
                        TransactionHelper.runInTransaction(() -> {
                            left.getBean(CoreSessionAccess.class).getSystemSession("default")
                                    .createDocumentModel("/", "rolled-back", "SysFolder").create();
                            TransactionHelper.setTransactionRollbackOnly();
                        });
                        verify(first, never()).runIndexingWorker(anyList());
                        verify(second, never()).runIndexingWorker(anyList());
                }));
    }

    @Test
    @EnabledIfSystemProperty(named = "test.opensearch.endpoint", matches = ".+")
    void actualCommittedEventsDriveWorkersAndRecursiveReindex() throws Exception {
        String endpoint = System.getProperty("test.opensearch.endpoint");
        String prefix = "integration-autoindex-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        try (var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", endpoint)::get).create()) {
            try {
                runner().withUserConfiguration(GuardedWorkers.class, StartupRepositories.class)
                        .withConfiguration(AutoConfigurations.of(OpenSearchServiceAutoConfiguration.class,
                                DefaultOpenSearchIndexesAutoConfiguration.class, TaskServiceAutoConfiguration.class))
                        .withPropertyValues("opensearch.addressList=" + endpoint,
                                "opensearch.indexName=" + indexes.get(0), "opensearch.vocabularies.indexName=" + indexes.get(1),
                                "opensearch.configuration.indexName=" + indexes.get(2),
                                "opensearch.embeddings.indexName=" + indexes.get(3), "opensearch.reindex.bucketReadSize=2",
                                "opensearch.reindex.onStartup=true")
                        .run(context -> {
                            assertThat(context).hasNotFailed();
                            var tasks = context.getBean(TaskService.class);
                            var service = context.getBean(OpenSearchService.class);
                            var session = context.getBean(CoreSessionAccess.class).getSystemSession("default");
                            var security = context.getBean(SecurityService.class);
                            var documents = new ArrayList<DocumentModel>();
                            TransactionHelper.runInTransaction(() -> {
                                for (int i = 0; i < 3; i++) {
                                    var document = session.createDocumentModel("/", "automatic-" + i, "SysFolder");
                                    document.create();
                                    documents.add(document);
                                }
                                session.save();
                            });
                            assertThat(tasks.awaitCompletion(Duration.ofSeconds(15))).isTrue();
                            service.refreshRepositoryIndex("default");
                            TransactionHelper.runInTransaction(() -> assertThat(service.queryAndAggregate(
                                    new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysFolder"))
                                            .getDocuments()).hasSize(3));
                            service.runReindexingWorker("default", "SELECT sys_id FROM SysFolder");
                            assertThat(tasks.awaitCompletion(Duration.ofSeconds(15))).isTrue();
                            String job = tasks.submitTask(new ScrollerTask.Builder(
                                    "scrollerIndexing", "bucketIndexing", "SELECT sys_id FROM SysFolder", "default", "system")
                                            .withBatchSize(2).build());
                            assertThat(tasks.awaitCompletion(Duration.ofSeconds(15))).isTrue();
                            assertThat(tasks.getStatus(job).getState()).isEqualTo(TaskStatus.State.COMPLETED);
                            assertThat(tasks.getStatus(job).getErrorMessage()).isNull();
                            TransactionHelper.runInTransaction(() -> {
                                session.removeDocument(new IdRef(documents.getFirst().getId()));
                                session.save();
                            });
                            assertThat(tasks.awaitCompletion(Duration.ofSeconds(15))).isTrue();
                            service.refreshRepositoryIndex("default");
                            TransactionHelper.runInTransaction(() -> assertThat(service.queryAndAggregate(
                                    new OpenSearchQueryBuilder(session, security).hxql("SELECT * FROM SysFolder"))
                                            .getDocuments()).hasSize(2));
                            assertThat(context.getBean(WorkerGuard.class).failure.get()).isNull();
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

    @Configuration(proxyBeanMethods = false)
    static class StartupRepositories {
        @Bean
        Repository vocabulariesRepository(ObjectProvider<DBSRepositoryServices> services) {
            return repository("default_vocabularies", services);
        }

        @Bean
        Repository configurationRepository(ObjectProvider<DBSRepositoryServices> services) {
            return repository("default_configuration", services);
        }

        private Repository repository(String name, ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new DBSRepositoryConfiguration();
                descriptor.name = name;
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository(name, "Startup reindex repository", false, false, factory, new PoolConfiguration());
        }
    }

    static class WorkerGuard {
        final AtomicReference<Throwable> failure = new AtomicReference<>();
    }

    @Configuration(proxyBeanMethods = false)
    static class GuardedWorkers {
        @Bean
        WorkerGuard workerGuard() {
            return new WorkerGuard();
        }

        @Bean
        TaskRunnerFactory guardedMemoryRunners(WorkerGuard guard) {
            return new TaskRunnerFactory() {
                @Override
                public <T extends Task> TaskRunner<T> createRunner(TaskService service) {
                    return new MemTaskRunner<>(service) {
                        @Override
                        public void initTaskProcessor(TaskProcessor<T> processor) {
                            super.initTaskProcessor(new TaskProcessor<>() {
                                @Override
                                public String getName() {
                                    return processor.getName();
                                }

                                @Override
                                public Class<T> getTaskClass() {
                                    return processor.getTaskClass();
                                }

                                @Override
                                public void process(T task) {
                                    try {
                                        processor.process(task);
                                    } catch (RuntimeException | Error failure) {
                                        guard.failure.compareAndSet(null, failure);
                                        throw failure;
                                    }
                                }
                            });
                        }
                    };
                }
            };
        }
    }
}
