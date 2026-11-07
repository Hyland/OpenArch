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
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.client.OpenSearchRestClientFactory;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.config.DefaultOpenSearchIndexesAutoConfiguration;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeOpenSearchServiceTest {

    @Test
    void legacyModeUsesTypedDefaultsWithoutSelectingTheNativeBackend() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(
                NativeOpenSearchAutoConfiguration.class, NativeSearchIndexingAutoConfiguration.class,
                DefaultOpenSearchIndexesAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(OpenSearchService.class)
                            .hasSingleBean(OpenSearchInlineListener.class);
                    for (String bean : List.of("documentsSearchIndex", "vocabulariesSearchIndex",
                            "configurationSearchIndex", "embeddingsSearchIndex")) {
                        assertThat(context.getBeanFactory().containsBeanDefinition(bean)).isTrue();
                        assertThat(context.getBeanFactory().containsSingleton(bean)).isFalse();
                    }
                });
    }

    @Test
    @EnabledIfSystemProperty(named = "native.opensearch.endpoint", matches = ".+")
    void nativeServiceBootsRealIndexesAndRetainsDocumentIndexUpdateQueryAndDelete() throws Exception {
        String endpoint = System.getProperty("native.opensearch.endpoint");
        String prefix = "native-search-" + UUID.randomUUID();
        List<String> indexes = List.of(prefix, prefix + "-vocab", prefix + "-config", prefix + "-embeddings");
        var tasks = mock(TaskService.class);
        when(tasks.awaitCompletion(any(), any(String[].class))).thenReturn(true);
        try (var admin = new OpenSearchRestClientFactory(Map.of("opensearch.addressList", endpoint)::get).create()) {
            try {
                new ApplicationContextRunner()
                        .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                        .withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                        NativeRepositoryTestConfiguration.class, Storage.class)
                        .withConfiguration(AutoConfigurations.of(NativeOpenSearchAutoConfiguration.class,
                                DefaultOpenSearchIndexesAutoConfiguration.class))
                        .withBean(TaskService.class, () -> tasks)
                        .withPropertyValues("opensearch.addressList=" + endpoint,
                                "opensearch.indexName=" + indexes.get(0), "opensearch.vocabularies.indexName=" + indexes.get(1),
                                "opensearch.configuration.indexName=" + indexes.get(2),
                                "opensearch.embeddings.indexName=" + indexes.get(3)).run(context -> {
                            assertThat(context).hasNotFailed();
                            var service = context.getBean(OpenSearchServiceImpl.class);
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
                                document.setPropertyValue("sys_title", "native update");
                                session.save();
                                service.indexNonRecursive(List.of(new IndexingCommand(document, IndexingCommand.Type.UPDATE,
                                        false, false)), false);
                            });
                            service.refreshRepositoryIndex("default");
                            TransactionHelper.runInTransaction(() -> {
                                var query = new OpenSearchQueryBuilder(session, security)
                                        .hxql("SELECT * FROM SysFolder WHERE sys_title = 'native update'");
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
        when(client.waitForYellowStatus(any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenThrow(new IllegalStateException("search unavailable"));
        new ApplicationContextRunner()
                    .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                    .withUserConfiguration(ImperativeTransactionAutoConfiguration.class, NativeRepositoryTestConfiguration.class,
                            Storage.class)
                    .withConfiguration(AutoConfigurations.of(NativeOpenSearchAutoConfiguration.class))
                    .withBean("openSearchClientFactory", Supplier.class, () -> (Supplier<OpenSearchClient>) () -> client)
                    .run(context -> assertThat(context).hasFailed());
        verify(client).close();
    }

    @Configuration(proxyBeanMethods = false)
    static class Storage {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "default";
                descriptor.isFulltextDisabled = true;
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("default", "Native indexed repository", true, false, factory, new PoolConfiguration());
        }
    }
}
