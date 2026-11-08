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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import javax.transaction.xa.XAResource;
import javax.transaction.xa.XAException;
import javax.transaction.xa.Xid;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionManager;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.UserTransaction;

import org.apache.geronimo.transaction.manager.TransactionManagerImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.jta.JtaTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class RepositoryTransactionAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(RepositoryTransactionAutoConfiguration.class));

    @Test
    void createsOneContextOwnedJtaManagerWithoutInstallingTheRuntime() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(TransactionManager.class).hasSingleBean(UserTransaction.class)
                               .hasSingleBean(PlatformTransactionManager.class);
            var manager = context.getBean(TransactionManager.class);
            assertThat(context.getBean(TransactionSynchronizationRegistry.class)).isSameAs(manager);
            assertThat(context.getBean(JtaTransactionManager.class).getTransactionManager()).isSameAs(manager);
            assertThat(context.getBean(RepositoryTransactionProperties.class).transactionTimeout()).isEqualTo(300);
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
        });
    }

    @Test
    void contextOwnedManagerLeavesAnExistingImperativeFacilityUsable() {
        new ApplicationContextRunner().withConfiguration(
                AutoConfigurations.of(ImperativeTransactionAutoConfiguration.class)).run(owner -> {
                    var imperativeManager = owner.getBean(TransactionManager.class);
                    runner.run(context -> {
                        assertThat(context).hasNotFailed();
                        var manager = context.getBean(TransactionManager.class);
                        assertThat(manager).isNotSameAs(imperativeManager);
                        var template = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
                        template.executeWithoutResult(status ->
                                assertDoesNotThrow(() -> assertThat(manager.getStatus()).isEqualTo(Status.STATUS_ACTIVE)));
                        template.executeWithoutResult(status -> status.setRollbackOnly());
                        assertDoesNotThrow(() -> assertThat(manager.getStatus()).isEqualTo(Status.STATUS_NO_TRANSACTION));
                        assertThat(RepositoryContainer.getTransactionManager()).isSameAs(imperativeManager);
                        assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
                    });
                    assertThat(RepositoryContainer.getTransactionManager()).isSameAs(imperativeManager);
                    TransactionHelper.runInTransaction(() -> assertThat(TransactionHelper.isTransactionActive()).isTrue());
                    assertThat(TransactionHelper.isTransactionActiveOrMarkedRollback()).isFalse();
                });
        assertThat(RepositoryContainer.getTransactionManager()).isNull();
    }

    @Test
    void bindsTheExistingTimeoutPropertyName() {
        runner.withPropertyValues("nuxeo.db.transactiontimeout=42").run(context -> {
            assertThat(context.getBean(RepositoryTransactionProperties.class).transactionTimeout()).isEqualTo(42);
        });
    }

    @Test
    void bindsTheCanonicalSpringTimeoutPropertyName() {
        runner.withPropertyValues("nuxeo.db.transaction-timeout=24").run(context -> {
            assertThat(context.getBean(RepositoryTransactionProperties.class).transactionTimeout()).isEqualTo(24);
        });
    }

    @Test
    void rejectsAnInvalidTimeout() {
        runner.withPropertyValues("nuxeo.db.transactiontimeout=0").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("transactionTimeout");
        });
    }

    @Test
    void commitsResourcesBeforeCompletionCallbacks() {
        runner.run(context -> {
            XAResource resource = mock(XAResource.class);
            Synchronization synchronization = mock(Synchronization.class);
            var manager = context.getBean(TransactionManager.class);
            new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(status -> {
                assertDoesNotThrow(() -> {
                    assertThat(manager.getStatus()).isEqualTo(Status.STATUS_ACTIVE);
                    assertThat(manager.getTransaction().enlistResource(resource)).isTrue();
                    manager.getTransaction().registerSynchronization(synchronization);
                });
            });
            var order = inOrder(resource, synchronization);
            order.verify(synchronization).beforeCompletion();
            order.verify(resource).commit(any(Xid.class), eq(true));
            order.verify(synchronization).afterCompletion(Status.STATUS_COMMITTED);
            assertDoesNotThrow(() -> assertThat(manager.getStatus()).isEqualTo(Status.STATUS_NO_TRANSACTION));
        });
    }

    @Test
    void rollsBackResourcesWithTheSpringTransaction() {
        runner.run(context -> {
            XAResource resource = mock(XAResource.class);
            var manager = context.getBean(TransactionManager.class);
            new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).executeWithoutResult(status -> {
                assertDoesNotThrow(() -> manager.getTransaction().enlistResource(resource));
                status.setRollbackOnly();
            });
            verify(resource).rollback(any(Xid.class));
            verify(resource, never()).commit(any(Xid.class), anyBoolean());
        });
    }

    @Test
    void honorsATransactionVetoBeforeCommittingResources() {
        runner.run(context -> {
            XAResource resource = mock(XAResource.class);
            Synchronization synchronization = mock(Synchronization.class);
            doThrow(new IllegalStateException("veto")).when(synchronization).beforeCompletion();
            var manager = context.getBean(TransactionManager.class);
            var template = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            assertThatThrownBy(() -> template.executeWithoutResult(status -> {
                assertDoesNotThrow(() -> {
                    manager.getTransaction().enlistResource(resource);
                    manager.getTransaction().registerSynchronization(synchronization);
                });
            })).isInstanceOf(UnexpectedRollbackException.class);
            verify(resource).rollback(any(Xid.class));
            verify(resource, never()).commit(any(Xid.class), eq(true));
        });
    }

    @Test
    void reportsResourceCommitFailuresToTheCaller() {
        runner.run(context -> {
            XAResource resource = mock(XAResource.class);
            assertDoesNotThrow(() -> doThrow(new XAException(XAException.XAER_RMERR))
                    .when(resource).commit(any(Xid.class), eq(true)));
            var manager = context.getBean(TransactionManager.class);
            var template = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            assertThatThrownBy(() -> template.executeWithoutResult(status -> assertDoesNotThrow(
                    () -> manager.getTransaction().enlistResource(resource))))
                    .isInstanceOf(TransactionException.class);
            assertDoesNotThrow(() -> assertThat(manager.getStatus()).isEqualTo(Status.STATUS_NO_TRANSACTION));
        });
    }

    @Test
    void suspendsAndRestoresTheOuterTransactionForRequiresNew() {
        runner.run(context -> {
            var platformManager = context.getBean(PlatformTransactionManager.class);
            var manager = context.getBean(TransactionManager.class);
            var inner = new TransactionTemplate(platformManager);
            inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            new TransactionTemplate(platformManager).executeWithoutResult(outerStatus -> assertDoesNotThrow(() -> {
                var outerTransaction = manager.getTransaction();
                inner.executeWithoutResult(innerStatus -> assertDoesNotThrow(
                        () -> assertThat(manager.getTransaction()).isNotSameAs(outerTransaction)));
                assertThat(manager.getTransaction()).isSameAs(outerTransaction);
            }));
        });
    }

    @Test
    void reusesAnApplicationSuppliedJtaManager() throws Exception {
        var applicationManager = new TransactionManagerImpl(30);
        runner.withBean(TransactionManager.class, () -> applicationManager).run(context -> {
            assertThat(context).hasSingleBean(TransactionManager.class);
            assertThat(context.getBean(JtaTransactionManager.class).getTransactionManager()).isSameAs(applicationManager);
        });
    }

    @Test
    void preservesAnApplicationSuppliedSpringTransactionManager() {
        PlatformTransactionManager applicationManager = mock(PlatformTransactionManager.class);
        runner.withBean(PlatformTransactionManager.class, () -> applicationManager).run(context -> {
            assertThat(context).hasSingleBean(PlatformTransactionManager.class).doesNotHaveBean(JtaTransactionManager.class);
            assertThat(context.getBean(PlatformTransactionManager.class)).isSameAs(applicationManager);
            assertThat(context).doesNotHaveBean(TransactionManager.class).doesNotHaveBean(UserTransaction.class);
        });
    }

    @Test
    void doesNotCreateAnUnrelatedManagerForAnApplicationUserTransaction() {
        UserTransaction userTransaction = mock(UserTransaction.class);
        runner.withBean(UserTransaction.class, () -> userTransaction).run(context -> {
            assertThat(context).hasSingleBean(UserTransaction.class).doesNotHaveBean(TransactionManager.class);
            assertThat(context.getBean(JtaTransactionManager.class).getUserTransaction()).isSameAs(userTransaction);
        });
    }

    @Test
    void isolatesTransactionsBetweenApplicationContexts() {
        runner.run(first -> runner.run(second -> {
            var firstManager = first.getBean(TransactionManager.class);
            var secondManager = second.getBean(TransactionManager.class);
            assertThat(firstManager).isNotSameAs(secondManager);
            assertDoesNotThrow(() -> {
                firstManager.begin();
                try {
                    secondManager.begin();
                    try {
                        assertThat(firstManager.getTransaction()).isNotSameAs(secondManager.getTransaction());
                    } finally {
                        secondManager.rollback();
                    }
                } finally {
                    firstManager.rollback();
                }
            });
            assertThat(RepositoryContainer.getTransactionManager()).isNull();
        }));
    }
}
