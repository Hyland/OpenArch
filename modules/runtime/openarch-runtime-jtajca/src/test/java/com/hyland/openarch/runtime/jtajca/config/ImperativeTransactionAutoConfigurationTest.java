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
package com.hyland.openarch.runtime.jtajca.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import javax.transaction.xa.XAResource;
import javax.transaction.xa.Xid;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionManager;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.UserTransaction;
import jakarta.transaction.RollbackException;
import jakarta.transaction.SystemException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.runtime.jtajca.ExternalTransactionInstallation;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;

class ImperativeTransactionAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ImperativeTransactionAutoConfiguration.class));

    @Test
    void nativeTransactionsUseTheSuppliedRegistryWithoutInitializingSharedMetrics() {
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            for (int contextIndex = 0; contextIndex < 2; contextIndex++) {
                var metrics = new MetricRegistry();
                runner.withBean(MetricRegistry.class, () -> metrics).run(context -> {
                    assertThat(context).hasNotFailed();
                    TransactionHelper.runInTransaction(() -> assertThat(metrics.counter(
                            MetricRegistry.name("nuxeo", "transactions", "concurrency")).getCount()).isEqualTo(1));
                    assertThat(TransactionHelper.startTransaction()).isTrue();
                    TransactionHelper.setTransactionRollbackOnly();
                    TransactionHelper.commitOrRollbackTransaction();
                    assertThat(metrics.counter(MetricRegistry.name("nuxeo", "transactions", "rollbacks"))
                            .getCount()).isEqualTo(1);
                    assertThat(metrics.counter(MetricRegistry.name("nuxeo", "transactions", "concurrency"))
                            .getCount()).isZero();
                    assertThat(metrics.timer(MetricRegistry.name("nuxeo", "transactions", "timer")).getCount())
                            .isEqualTo(2);
                });
                assertThat(RepositoryContainer.getTransactionManager()).isNull();
            }
            shared.verifyNoInteractions();
        }
    }

    @Test
    void compatibilityDefaultRegistryDoesNotInitializeGlobalMetrics() {
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
                assertThat(context).hasNotFailed();
                var metrics = context.getBean(MetricRegistry.class);
                TransactionHelper.runInTransaction(() -> assertThat(TransactionHelper.isTransactionActive()).isTrue());
                assertThat(metrics.timer(MetricRegistry.name("nuxeo", "transactions", "timer")).getCount()).isEqualTo(1);
            });
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void nativeFacilityStartsWithoutRuntimeApi() {
        runner.withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(TransactionManager.class);
                    TransactionHelper.runInTransaction(() -> assertThat(TransactionHelper.isTransactionActive()).isTrue());
                });
    }

    @Test
    void ownsTheExistingHelperFacilityWithoutRuntimePropertyAcquisitionAndCommitsRealXaResources() {
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
        try (var legacy = mockStatic(Framework.class)) {
            runner.withPropertyValues("nuxeo.db.transactiontimeout=42").run(context -> {
                assertThat(context).hasNotFailed();
                var manager = context.getBean(TransactionManager.class);
                assertThat(manager).isSameAs(RepositoryContainer.getTransactionManager());
                assertThat(context.getBean(UserTransaction.class)).isSameAs(RepositoryContainer.getUserTransaction());
                assertThat(context.getBean(TransactionSynchronizationRegistry.class)).isSameAs(manager);
                assertThat(context.getBean(RepositoryTransactionProperties.class).transactionTimeout()).isEqualTo(42);
                var resource = mock(XAResource.class);
                var synchronization = mock(Synchronization.class);
                TransactionHelper.runInTransaction(() -> {
                    try {
                        assertThat(manager.getStatus()).isEqualTo(Status.STATUS_ACTIVE);
                        assertThat(TransactionHelper.getTransactionTimeToLive()).isBetween(40, 42);
                        assertThat(manager.getTransaction().enlistResource(resource)).isTrue();
                        manager.getTransaction().registerSynchronization(synchronization);
                    } catch (RollbackException | SystemException e) {
                        throw new AssertionError(e);
                    }
                });
                var order = inOrder(resource, synchronization);
                order.verify(synchronization).beforeCompletion();
                order.verify(resource).commit(any(Xid.class), eq(true));
                order.verify(synchronization).afterCompletion(Status.STATUS_COMMITTED);
                assertThat(manager.getStatus()).isEqualTo(Status.STATUS_NO_TRANSACTION);
            });
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void contextClosureKeepsTheFacilityUntilItsLastNativeOwnerCloses() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.run(first -> runner.run(second -> {
                var manager = first.getBean(TransactionManager.class);
                assertThat(second.getBean(TransactionManager.class)).isSameAs(manager);
                first.getSourceApplicationContext().close();
                assertThat(RepositoryContainer.getTransactionManager()).isSameAs(manager);
                TransactionHelper.runInTransaction(() -> assertThat(TransactionHelper.isTransactionActive()).isTrue());
            }));
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void borrowedLegacyInstallationIsNotUninstalledByANativeContext() {
        var legacyOwner = new ExternalTransactionInstallation();
        legacyOwner.activate(300, new MetricRegistry());
        try {
            var manager = RepositoryContainer.getTransactionManager();
            try (var legacy = mockStatic(Framework.class)) {
                runner.run(context -> assertThat(context.getBean(TransactionManager.class)).isSameAs(manager));
                assertThat(RepositoryContainer.getTransactionManager()).isSameAs(manager);
                legacy.verifyNoInteractions();
            }
        } finally {
            legacyOwner.deactivate();
        }
    }

    @Test
    void closingANativeLeaseDoesNotClearAnExternalReplacement() {
        var lease = ImperativeTransactionFacility.open(300, new MetricRegistry());
        var external = new ExternalTransactionInstallation();
        external.deactivate();
        try {
            external.activate(300, new MetricRegistry());
            var replacement = RepositoryContainer.getTransactionManager();
            lease.close();
            lease.close();
            assertThat(RepositoryContainer.getTransactionManager()).isSameAs(replacement);
        } finally {
            lease.close();
            external.deactivate();
        }
    }

    @Test
    void invalidConfigurationAndExplicitApplicationManagersCreateNoNativeFacility() {
        runner.withPropertyValues("nuxeo.db.transactiontimeout=0").run(context -> assertThat(context).hasFailed());
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
        runner.withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ImperativeTransactionFacility.class));
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
    }

    @Test
    void compatibilityModeOwnsTheSameFacilityWithoutAnXmlActivator() {
        try (var framework = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.withPropertyValues("openarch.runtime.mode=legacy")
                    .withBean(MetricRegistry.class, MetricRegistry::new)
                    .run(context -> {
                        assertThat(context).hasNotFailed().hasSingleBean(ImperativeTransactionFacility.class);
                        assertThat(context.getBean(TransactionManager.class))
                                .isSameAs(RepositoryContainer.getTransactionManager());
                        TransactionHelper.runInTransaction(() ->
                                assertThat(TransactionHelper.isTransactionActive()).isTrue());
                    });
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
            framework.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void transactionWrappersRequireOwnersBeforeRegisteringMetrics() {
        var metrics = mock(MetricRegistry.class);
        assertThatThrownBy(() -> new RepositoryContainer.UserTransactionImpl(null, metrics))
                .isInstanceOf(NullPointerException.class).hasMessage("Transaction manager is required");
        verifyNoInteractions(metrics);
        var manager = mock(TransactionManager.class);
        assertThatThrownBy(() -> new RepositoryContainer.UserTransactionImpl(manager, null))
                .isInstanceOf(NullPointerException.class).hasMessage("Transaction metrics registry is required");
        verifyNoInteractions(manager);
    }

    @Test
    void missingFacilityMetricsFailBeforeInstallingATransactionManager() {
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
        assertThatThrownBy(() -> ImperativeTransactionFacility.open(300, null))
                .isInstanceOf(NullPointerException.class).hasMessage("metrics");
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
    }
}
