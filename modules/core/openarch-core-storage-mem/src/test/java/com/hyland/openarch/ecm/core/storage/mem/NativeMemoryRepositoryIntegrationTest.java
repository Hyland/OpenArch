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
package com.hyland.openarch.ecm.core.storage.mem;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import io.dropwizard.metrics5.SharedMetricRegistries;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.SessionImpl;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.api.validation.config.DocumentValidationAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.CoreSessionServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.DocumentEnrichmentAutoConfiguration;
import com.hyland.openarch.ecm.core.config.TrashServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventRaiserAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventSenderAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.repository.config.RepositoryServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;
import com.hyland.openarch.ecm.core.security.config.SecurityServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.config.DBSRepositoryServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.dbs.DBSCachingRepository;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.JtaActivator;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;
import com.hyland.openarch.runtime.springboot.config.RepositoryLoginAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeMemoryRepositoryIntegrationTest {

    private final JtaActivator transactions = new JtaActivator();

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(KeyValueAutoConfiguration.class, ConfigurationPersistenceAutoConfiguration.class,
                    SchemaAutoConfiguration.class,
                    RepositoryManagerAutoConfiguration.class, ClusterNodeAutoConfiguration.class,
                    SecurityServiceAutoConfiguration.class, DocumentEnrichmentAutoConfiguration.class,
                    DocumentValidationAutoConfiguration.class, BlobServiceAutoConfiguration.class,
                    DocumentBlobServiceAutoConfiguration.class, EventServiceAutoConfiguration.class,
                    DocumentEventSenderAutoConfiguration.class, DocumentEventRaiserAutoConfiguration.class,
                    MetricsRegistryAutoConfiguration.class, RepositoryServiceAutoConfiguration.class,
                    CoreSessionServiceAutoConfiguration.class, TrashServiceAutoConfiguration.class,
                    RepositoryLoginAutoConfiguration.class, DBSRepositoryServicesAutoConfiguration.class))
            .withUserConfiguration(MemoryAssembly.class);

    @BeforeEach
    void startExistingImperativeTransactionFacility() {
        assertThat(Framework.isInitialized()).isFalse();
        // Keep the existing manager/helper; only replace its legacy deployment-property source.
        try (var legacyProperties = mockStatic(Framework.class)) {
            legacyProperties.when(() -> Framework.getProperty(RepositoryContainer.TX_TIMEOUT_PROPERTY,
                    RepositoryContainer.TX_TIMEOUT_PROPERTY_DEFAULT)).thenReturn("300");
            transactions.activate();
        }
    }

    @AfterEach
    void stopTransactionFacility() {
        TransactionHelper.commitOrRollbackTransaction();
        transactions.deactivate();
    }

    @Test
    void createsReadsUpdatesAndRollsBackAgainstARealMemoryBackendWithoutRuntimeLookups() {
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            for (boolean caching : new boolean[] { false, true }) {
                runner.withPropertyValues("native.memory.cache=" + caching).run(context -> {
                    assertThat(context).hasNotFailed();
                    var sessions = context.getBean(CoreSessionService.class);
                    CoreSession session = sessions.createCoreSession(null, new SystemPrincipal());
                    var id = new AtomicReference<String>();
                    TransactionHelper.runInTransaction(() -> {
                        var document = session.createDocumentModel("/", "folder", "SysFolder");
                        document.create();
                        document.setPropertyValue(SYS_TITLE, "Created");
                        session.save();
                        id.set(document.getId());
                    });
                    var ref = new IdRef(id.get());
                    TransactionHelper.runInTransaction(() -> {
                        var document = session.getDocument(ref);
                        assertThat(document.getPropertyValue(SYS_TITLE)).isEqualTo("Created");
                        document.setPropertyValue(SYS_TITLE, "Committed");
                        session.save();
                    });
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
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void independentContextsDoNotShareRepositoryStateOrTransactionSessions() {
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.run(first -> runner.run(second -> {
                assertThat(first).hasNotFailed();
                assertThat(second).hasNotFailed();
                var firstSession = first.getBean(CoreSessionService.class).createCoreSession(null, new SystemPrincipal());
                var secondSession = second.getBean(CoreSessionService.class).createCoreSession(null, new SystemPrincipal());
                TransactionHelper.runInTransaction(() -> {
                    var document = firstSession.createDocumentModel("/", "only-first", "SysFolder");
                    document.create();
                    firstSession.save();
                    assertThat(secondSession.exists(new IdRef(document.getId()))).isFalse();
                    assertThat(((SessionImpl) firstSession).getSession())
                            .isNotSameAs(((SessionImpl) secondSession).getSession());
                    assertThat(first.getBean(DBSRepositoryServices.class).bufferedTasks())
                            .isNotSameAs(second.getBean(DBSRepositoryServices.class).bufferedTasks());
                });
            }));
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void bindsLegacyQueryAndDeltaPropertiesWithoutGlobalRuntimeReads() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.withPropertyValues("com.hyland.openarch.dbs.query.log_min_duration_ms=25",
                    "com.hyland.openarch.core.delta.disabled=true").run(context -> {
                        assertThat(context.getBean(DBSRepositoryServices.class).queryLogMinDurationNanos())
                                .isEqualTo(25_000_000);
                        assertThat(context.getBean(DBSRepositoryServices.class).deltasDisabled()).isTrue();
                    });
            legacy.verifyNoInteractions();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class MemoryAssembly {
        @Bean
        ContentModelResource bootstrapModel() {
            return new ContentModelResource("openarch-core:bootstrap-model",
                    Objects.requireNonNull(SessionImpl.class.getResource("/model/bootstrap-model.json")), false, 0);
        }

        @Bean
        Repository memoryRepository(ObjectProvider<DBSRepositoryServices> services, Environment environment) {
            boolean caching = environment.getProperty("native.memory.cache", Boolean.class, false);
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                var repository = new MemRepository(descriptor, services.getObject());
                if (!caching) {
                    return repository;
                }
                descriptor.cacheTTL = 20L;
                descriptor.cacheMaxSize = 10000L;
                descriptor.cacheConcurrencyLevel = 16;
                return new DBSCachingRepository(repository, descriptor);
            };
            return new Repository("native", "Native memory repository", true, false, factory, new PoolConfiguration());
        }

        @Bean
        PrincipalFactory principalFactory() {
            return name -> {
                throw new LoginException("This repository fixture only enables system logins");
            };
        }
    }
}
