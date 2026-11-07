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
package com.hyland.openarch.ecm.core.storage.mongodb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.mongodb.client.MongoClients;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.config.NativeCoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.storage.dbs.DBSCachingRepository;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.dbs.DBSPubSubInvalidator;
import com.hyland.openarch.ecm.core.storage.mongodb.config.DefaultMongoDBRepositoriesAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.mongodb.config.MongoDBRepositoriesProperties;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class DefaultMongoDBRepositoriesTest {

    @TempDir
    Path blobs;

    private final ApplicationContextRunner metadata = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DefaultMongoDBRepositoriesAutoConfiguration.class))
            .withBean(ConfigurationService.class, () -> mock(ConfigurationService.class))
            .withBean(MongoDBConnectionService.class, () -> mock(MongoDBConnectionService.class));

    @Test
    void defaultDefinitionsRetainXmlNamesLabelsPoolsCachingAndPerRepositoryLimits() {
        try (var legacy = mockStatic(Framework.class)) {
            metadata.run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBeansOfType(Repository.class)).containsOnlyKeys(
                        "defaultRepository", "vocabulariesRepository", "configurationRepository");
                var properties = context.getBean(MongoDBRepositoriesProperties.class);
                for (String name : List.of("default", "default_vocabularies", "default_configuration")) {
                    var descriptor = properties.descriptor(name, name.equals("default") ? 15728640 : 131072);
                    assertThat(descriptor.label).isEqualTo("label." + name + ".repository");
                    assertThat(descriptor.pool.getMinPoolSize()).isZero();
                    assertThat(descriptor.pool.getMaxPoolSize()).isEqualTo(20);
                    assertThat(descriptor.pool.getBlockingTimeoutMillis()).isEqualTo(100);
                    assertThat(descriptor.isFulltextSearchDisabled()).isFalse();
                    assertThat(descriptor.isFullTextStoredInBlob()).isFalse();
                    assertThat(descriptor.getFulltextFieldSizeLimit()).isEqualTo(name.equals("default") ? 15728640 : 131072);
                    assertThat(descriptor.isCacheEnabled()).isTrue();
                    assertThat(descriptor.cacheMaxSize).isEqualTo(1000);
                    assertThat(descriptor.cacheConcurrencyLevel).isEqualTo(10);
                    assertThat(descriptor.cacheTTL).isEqualTo(10);
                    assertThat(descriptor.clusterInvalidatorClass).isEqualTo(DBSPubSubInvalidator.class);
                }
                assertThat(context.getBean("defaultRepository", Repository.class).getDefault()).isNull();
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void compatibilityDefaultsUseSpringMetadataWithoutInitializingRuntimeBackends() {
        try (var legacy = mockStatic(Framework.class)) {
            metadata.withConfiguration(AutoConfigurations.of(RepositoryManagerAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
                        assertThat(context).hasNotFailed().hasBean("defaultRepository")
                                .hasBean("vocabulariesRepository").hasBean("configurationRepository");
                        assertThat(context.getBean(RepositoryManager.class).getRepositoryNames())
                                .containsExactlyInAnyOrder("default", "default_vocabularies", "default_configuration");
                    });
            legacy.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void existingDottedPropertiesBindWithoutJvmPropertyCopyingAndIndividualBeansCanBeReplaced(String mode) {
        var custom = new Repository();
        metadata.withBean("defaultRepository", Repository.class, () -> custom)
                .withPropertyValues("openarch.runtime.mode=" + mode, "nuxeo.dbs.min-pool-size=2", "nuxeo.dbs.max-pool-size=7",
                        "nuxeo.dbs.blocking-timeout-millis=650", "nuxeo.dbs.fulltext.disabled=true",
                        "nuxeo.dbs.fulltext.storedInBlob=true", "nuxeo.dbs.fulltext.fieldSizeLimit=4096",
                        "nuxeo.dbs.cache.maxSize=300", "nuxeo.dbs.cache.concurrencyLevel=4", "nuxeo.dbs.cache.ttl=55")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("defaultRepository")).isSameAs(custom);
                    assertThat(context).hasBean("vocabulariesRepository").hasBean("configurationRepository");
                    var descriptor = context.getBean(MongoDBRepositoriesProperties.class).descriptor("default", 15728640);
                    assertThat(descriptor.pool.getMinPoolSize()).isEqualTo(2);
                    assertThat(descriptor.pool.getMaxPoolSize()).isEqualTo(7);
                    assertThat(descriptor.pool.getBlockingTimeoutMillis()).isEqualTo(650);
                    assertThat(descriptor.isFulltextSearchDisabled()).isTrue();
                    assertThat(descriptor.isFullTextStoredInBlob()).isTrue();
                    assertThat(descriptor.getFulltextFieldSizeLimit()).isEqualTo(4096);
                    assertThat(descriptor.cacheMaxSize).isEqualTo(300);
                    assertThat(descriptor.cacheConcurrencyLevel).isEqualTo(4);
                    assertThat(descriptor.cacheTTL).isEqualTo(55);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void factoriesCaptureDescriptorsAndLateSuppliedOwnersWithoutARegistry(String mode) {
        var descriptor = new AtomicReference<MongoDBRepositoryDescriptor>();
        var connections = new AtomicReference<MongoDBConnectionService>();
        var configurations = new AtomicReference<ConfigurationService>();
        var services = mock(DBSRepositoryServices.class);
        var names = new ArrayList<String>();
        try (var legacy = mockStatic(Framework.class);
                var backends = mockConstruction(MongoDBRepository.class, (backend, construction) -> {
                    assertThat(construction.arguments()).hasSize(5);
                    descriptor.set((MongoDBRepositoryDescriptor) construction.arguments().getFirst());
                    assertThat(construction.arguments().get(1)).isSameAs(services);
                    assertThat(construction.arguments().get(2)).isSameAs(connections.get());
                    assertThat(construction.arguments().get(3)).isSameAs(configurations.get());
                    assertThat(construction.arguments().get(4)).isEqualTo(true);
                    names.add(descriptor.get().name);
                });
                var caches = mockConstruction(DBSCachingRepository.class, (cache, construction) -> {
                    assertThat(construction.arguments()).hasSize(2);
                    assertThat(construction.arguments().getFirst()).isSameAs(backends.constructed().getLast());
                    assertThat(construction.arguments().get(1)).isSameAs(descriptor.get());
                })) {
            metadata.withPropertyValues("openarch.runtime.mode=" + mode,
                    MongoDBRepository.TRANSACTIONS_ENABLED_PROP + "=true").run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(backends.constructed()).isEmpty();
                connections.set(context.getBean(MongoDBConnectionService.class));
                configurations.set(context.getBean(ConfigurationService.class));
                context.getBeanFactory().registerSingleton("receivingDBSRepositoryServices", services);
                for (var repository : context.getBeansOfType(Repository.class).values()) {
                    assertThat(repository.getRepositoryFactory().call()).isSameAs(caches.constructed().getLast());
                }
            });
            assertThat(names).containsExactlyInAnyOrder("default", "default_vocabularies", "default_configuration");
            assertThat(backends.constructed()).hasSize(3);
            assertThat(caches.constructed()).hasSize(3);
            legacy.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void missingExecutionOwnersFailOnlyOnFactoryUseBeforeBackendConstruction(String mode) {
        try (var backends = mockConstruction(MongoDBRepository.class)) {
            metadata.withPropertyValues("openarch.runtime.mode=" + mode).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("defaultRepository", Repository.class)
                        .getRepositoryFactory().call()).isInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("DBSRepositoryServices");
                assertThat(backends.constructed()).isEmpty();
            });
        }
    }
    @Test
    void additionalSpringRepositoryContributionsComposeWithMongoDBDefaults() {
        var additional = new Repository("custom", "Custom Repository", false, false, () -> null, null);
        metadata.withConfiguration(AutoConfigurations.of(RepositoryManagerAutoConfiguration.class))
                .withBean("customRepository", Repository.class, () -> additional)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var manager = context.getBean(RepositoryManager.class);
                    assertThat(manager.getRepositoryNames()).containsExactlyInAnyOrder(
                            "default", "default_vocabularies", "default_configuration", "custom");
                    assertThat(manager.getRepository("custom")).isSameAs(additional);
                });
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @EnabledIfSystemProperty(named = "native.mongodb.server", matches = ".+")
    void productionDefaultsBootAllThreeCachedRepositoriesAndRetainCommitRollbackAndClustering(boolean transactions) {
        String server = System.getProperty("native.mongodb.server");
        String database = "native_defaults_" + UUID.randomUUID().toString().replace("-", "");
        try (var legacy = mockStatic(Framework.class)) {
            new ApplicationContextRunner().withUserConfiguration(Authentication.class)
                    .withConfiguration(AutoConfigurations.of(NativeCoreServicesAutoConfiguration.class,
                            DefaultMongoDBRepositoriesAutoConfiguration.class,
                            DefaultLocalBlobProviderAutoConfiguration.class))
                    .withPropertyValues("nuxeo.mongodb.server=" + server, "nuxeo.mongodb.dbname=" + database,
                            MongoDBRepository.TRANSACTIONS_ENABLED_PROP + "=" + transactions,
                            "nuxeo.dbs.fulltext.disabled=true", "repository.clustering.enabled=true",
                            "repository.clustering.id=native-defaults", "nuxeo.binarystores.root=" + blobs,
                            "nuxeo.data.dir=" + blobs).run(context -> {
                                assertThat(context).hasNotFailed();
                                var manager = context.getBean(RepositoryManager.class);
                                assertThat(manager.getRepositoryNames()).containsExactlyInAnyOrder(
                                        "default", "default_vocabularies", "default_configuration");
                                assertThat(manager.getDefaultRepositoryName()).isEqualTo("default");
                                var repositories = context.getBean(RepositoryService.class);
                                var sessions = context.getBean(CoreSessionAccess.class);
                                for (String name : manager.getRepositoryNames()) {
                                    assertThat(repositories.getRepository(name)).isInstanceOf(DBSCachingRepository.class);
                                    assertThat(((DBSCachingRepository) repositories.getRepository(name)).supportsTransactions())
                                            .isEqualTo(transactions);
                                    var session = sessions.getSystemSession(name);
                                    TransactionHelper.runInTransaction(() -> {
                                        var document = session.createDocumentModel("/", "committed",
                                                name.equals("default") ? "SysFile" : "SysFolder");
                                        document.create();
                                        if (name.equals("default")) {
                                            document.setPropertyValue(SYSFILE_BLOB, new StringBlob("native production " + name));
                                        }
                                        session.save();
                                    });
                                    TransactionHelper.runInTransaction(() -> {
                                        assertThat(session.getChildren(session.getRootDocument().getRef())).hasSize(1);
                                        var document = session.createDocumentModel("/", "rolled-back", "SysFolder");
                                        document.create();
                                        session.save();
                                        TransactionHelper.setTransactionRollbackOnly();
                                    });
                                    TransactionHelper.runInTransaction(() -> {
                                        var children = session.getChildren(session.getRootDocument().getRef());
                                        assertThat(children).hasSize(1);
                                        var document = session.getDocument(new IdRef(children.getFirst().getId()));
                                        assertThat(document.getName()).isEqualTo("committed");
                                        if (name.equals("default")) {
                                            Blob blob = (Blob) document.getPropertyValue(SYSFILE_BLOB);
                                            assertThat(assertDoesNotThrow(blob::getString))
                                                    .isEqualTo("native production " + name);
                                        }
                                    });
                                }
                            });
            legacy.verifyNoInteractions();
        } finally {
            try (var client = MongoClients.create(server)) {
                client.getDatabase(database).drop();
            }
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Authentication {
        @Bean
        PrincipalFactory principalFactory() {
            return name -> {
                throw new LoginException("Only system login is enabled in this fixture");
            };
        }

        @Bean
        LoginServiceImpl loginService(PrincipalFactory principals) {
            return new LoginServiceImpl(principals);
        }
    }
}
