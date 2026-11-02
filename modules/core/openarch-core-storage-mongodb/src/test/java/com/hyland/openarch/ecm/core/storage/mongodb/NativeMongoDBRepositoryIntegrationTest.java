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

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.mongodb.client.MongoClients;
import io.dropwizard.metrics5.SharedMetricRegistries;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.security.expr.ExpressionSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.storage.dbs.DBSCachingRepository;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepository;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.jtajca.JtaActivator;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeMongoDBRepositoryIntegrationTest {

    private final JtaActivator transactions = new JtaActivator();
    private final List<String> databases = new ArrayList<>();
    private final String databasePrefix = "native_repo_" + UUID.randomUUID().toString().replace("-", "");
    private final String server = server();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RepositoryMongoDBAutoConfiguration.class))
            .withUserConfiguration(NativeRepositoryTestConfiguration.class, MongoAssembly.class)
            .withPropertyValues("nuxeo.mongodb.server=" + server);

    @BeforeEach
    void startExistingImperativeTransactionFacility() {
        assertThat(Framework.isInitialized()).isFalse();
        try (var legacyProperties = mockStatic(Framework.class)) {
            legacyProperties.when(() -> Framework.getProperty(RepositoryContainer.TX_TIMEOUT_PROPERTY,
                    RepositoryContainer.TX_TIMEOUT_PROPERTY_DEFAULT)).thenReturn("300");
            transactions.activate();
        }
    }

    @AfterEach
    void cleanUpOnlyOwnedDatabasesAndTransactionFacility() {
        try {
            TransactionHelper.commitOrRollbackTransaction();
        } finally {
            transactions.deactivate();
            try (var client = MongoClients.create(server)) {
                databases.forEach(name -> client.getDatabase(name).drop());
            }
        }
    }

    @Test
    void commitsAndRollsBackRealDocumentsInBothTransactionAndCacheModesWithoutRuntimeLookups() {
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            for (boolean nativeTransactions : new boolean[] { false, true }) {
                for (boolean caching : new boolean[] { false, true }) {
                    String database = ownedDatabase("_" + nativeTransactions + "_" + caching);
                    configured(database, nativeTransactions, caching).run(context -> {
                        assertThat(context).hasNotFailed();
                        var repository = (DBSRepository) context.getBean(RepositoryService.class).getRepository("native");
                        assertThat(repository.supportsTransactions()).isEqualTo(nativeTransactions);
                        CoreSession session = context.getBean(CoreSessionService.class)
                                                     .createCoreSession(null, new SystemPrincipal());
                        var id = new AtomicReference<String>();
                        TransactionHelper.runInTransaction(() -> {
                            var document = session.createDocumentModel("/", "folder", "SysFolder");
                            document.create();
                            document.setPropertyValue(SYS_TITLE, "Committed");
                            session.save();
                            id.set(document.getId());
                        });
                        var ref = new IdRef(id.get());
                        TransactionHelper.startTransaction();
                        try {
                            session.getDocument(ref).setPropertyValue(SYS_TITLE, "Rolled back");
                            session.save();
                        } finally {
                            TransactionHelper.setTransactionRollbackOnly();
                            TransactionHelper.commitOrRollbackTransaction();
                        }
                        TransactionHelper.runInTransaction(() ->
                                assertThat(session.getDocument(ref).getPropertyValue(SYS_TITLE)).isEqualTo("Committed"));
                    });
                }
            }
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void reloadsPersistedPolicyConfigurationInAFreshNativeContext() {
        String database = ownedDatabase("_configuration");
        try (var legacy = mockStatic(Framework.class)) {
            configured(database, false, false).run(context -> {
                assertThat(context).hasNotFailed();
                context.getBean(SecurityService.class).setSecurityPolicies("native", Map.of("custom",
                        new ExpressionSecurityPolicyConfig(null, Set.of("SysFolder"), Set.of(READ), null, "true")));
            });
            configured(database, false, false).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(SecurityService.class).getSecurityPoliciesWithVersion("native")
                                  .policies().getSecurityPolicyConfigMap()).containsKey("custom");
            });
            legacy.verifyNoInteractions();
        }
    }

    private ApplicationContextRunner configured(String database, boolean nativeTransactions, boolean caching) {
        return runner.withPropertyValues("nuxeo.mongodb.dbname=" + database,
                MongoDBRepository.TRANSACTIONS_ENABLED_PROP + "=" + nativeTransactions,
                "native.mongodb.cache=" + caching);
    }

    private String ownedDatabase(String suffix) {
        String database = databasePrefix + suffix;
        databases.add(database);
        return database;
    }

    private static String server() {
        String configured = System.getProperty("nuxeo.mongodb.server",
                "mongodb://localhost:27017/?directConnection=true");
        return configured.startsWith("mongodb://") || configured.startsWith("mongodb+srv://") ? configured
                : "mongodb://" + configured;
    }

    @Configuration(proxyBeanMethods = false)
    static class MongoAssembly {
        @Bean
        Repository mongoRepository(ObjectProvider<DBSRepositoryServices> services,
                ObjectProvider<MongoDBConnectionService> connections, ConfigurationService configurations,
                Environment environment) {
            boolean nativeTransactions = environment.getProperty(MongoDBRepository.TRANSACTIONS_ENABLED_PROP,
                    Boolean.class, false);
            boolean caching = environment.getProperty("native.mongodb.cache", Boolean.class, false);
            RepositoryFactory factory = () -> {
                var descriptor = new MongoDBRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                var repository = new MongoDBRepository(descriptor, services.getObject(), connections.getObject(),
                        configurations, nativeTransactions);
                if (!caching) {
                    return repository;
                }
                descriptor.cacheTTL = 20L;
                descriptor.cacheMaxSize = 10000L;
                descriptor.cacheConcurrencyLevel = 16;
                return new DBSCachingRepository(repository, descriptor);
            };
            return new Repository("native", "Native MongoDB repository", true, false, factory, new PoolConfiguration());
        }
    }
}
