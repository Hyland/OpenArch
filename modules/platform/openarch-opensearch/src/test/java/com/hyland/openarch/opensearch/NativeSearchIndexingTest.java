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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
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
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.config.DefaultOpenSearchIndexesAutoConfiguration;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeSearchIndexingTest {

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withUserConfiguration(ImperativeTransactionAutoConfiguration.class, NativeRepositoryTestConfiguration.class,
                        NativeOpenSearchServiceTest.Storage.class)
                .withConfiguration(AutoConfigurations.of(NativeSearchIndexingAutoConfiguration.class));
    }

    @Test
    void compatibilityListenerUsesTypedConfigurationWithoutStartingNativeTaskWorkers() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(NativeSearchIndexingAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(OpenSearchInlineListener.class);
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .extracting(TaskProcessorConfiguration::name).containsExactlyInAnyOrder(
                                    "scroller", "setProperties", "setSystemProperties", "updateReadAcls",
                                    "indexing", "bucketIndexing", "scrollerIndexing");
                    var definition = context.getBean("openSearchInlineListenerDescriptor", EventListenerDescriptor.class);
                    assertThat(definition.getName()).isEqualTo("openSearchInlineListener");
                    assertThat(definition.getPriority()).isEqualTo(500);
                    assertThat(definition.getEvents()).containsExactlyInAnyOrder("documentModified", "documentCreated",
                            "documentCreatedByCopy", "documentMoved", "documentRestored", "documentSecurityUpdated",
                            "documentRemoved", "aboutToCheckIn", "documentCheckedOut", "documentCheckedIn",
                            "binaryTextUpdated", "childrenOrderChanged", "documentTrashed", "documentUntrashed",
                            "afterMakeRecord", "afterSetRetention", "afterExtendRetention", "afterSetLegalHold",
                            "afterRemoveLegalHold");
                    assertThat(definition.asEventListener()).isSameAs(context.getBean(OpenSearchInlineListener.class));
                });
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
    @EnabledIfSystemProperty(named = "native.opensearch.endpoint", matches = ".+")
    void actualCommittedEventsDriveNativeWorkersAndRecursiveReindexWithoutRuntimeAcquisition() throws Exception {
        String endpoint = System.getProperty("native.opensearch.endpoint");
        String prefix = "native-autoindex-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        try (var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", endpoint)::get).create()) {
            try {
                runner().withUserConfiguration(GuardedWorkers.class)
                        .withConfiguration(AutoConfigurations.of(NativeOpenSearchAutoConfiguration.class,
                                DefaultOpenSearchIndexesAutoConfiguration.class, TaskServiceAutoConfiguration.class))
                        .withPropertyValues("opensearch.addressList=" + endpoint,
                                "opensearch.indexName=" + indexes.get(0), "opensearch.vocabularies.indexName=" + indexes.get(1),
                                "opensearch.configuration.indexName=" + indexes.get(2),
                                "opensearch.embeddings.indexName=" + indexes.get(3), "opensearch.reindex.bucketReadSize=2")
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
                            String job = tasks.submitTask(new com.hyland.openarch.async.tasks.message.ScrollerTask.Builder(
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
