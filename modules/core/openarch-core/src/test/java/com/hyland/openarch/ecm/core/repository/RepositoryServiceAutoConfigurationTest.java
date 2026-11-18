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
package com.hyland.openarch.ecm.core.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManagerImpl;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.model.InternalSession;
import com.hyland.openarch.ecm.core.repository.config.RepositoryServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.config.RepositoryStartupProperties;
import com.hyland.openarch.ecm.core.storage.config.DBSRepositoryServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.cluster.BasicClusterService;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class RepositoryServiceAutoConfigurationTest {

    @Test
    void bootDiscoversDbsServicesAndPreservesApplicationOverridesWithoutACoreBundleImport() {
        String exclusions = String.join(",", ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader())
                .getCandidates().stream().filter(name -> !name.equals(DBSRepositoryServicesAutoConfiguration.class.getName()))
                .toList());
        var supplied = mock(DBSRepositoryServices.class);
        new ApplicationContextRunner().withUserConfiguration(Discovery.class)
                .withBean(DBSRepositoryServices.class, () -> supplied)
                .withPropertyValues("spring.autoconfigure.exclude=" + exclusions)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(DBSRepositoryServicesAutoConfiguration.class)
                            .hasSingleBean(DBSRepositoryServices.class);
                    assertThat(context.getBean(DBSRepositoryServices.class)).isSameAs(supplied);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Discovery {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(RepositoryManagerAutoConfiguration.class, ClusterNodeAutoConfiguration.class,
                    RepositoryServiceAutoConfiguration.class))
            ;

    @Test
    void invokesContentInitializersInSpringOrder() {
        var calls = new ArrayList<String>();
        class Initializer implements RepositoryContentInitializer, Ordered {
            private final int order;

            Initializer(int order) {
                this.order = order;
            }

            @Override
            public int getOrder() {
                return order;
            }

            @Override
            public void initialize(String name) {
                calls.add(order + ":" + name);
            }
        }
        try (var transactions = imperativeTransactions()) {
            runner.withBean(Repository.class,
                    () -> descriptor("default", () -> mock(com.hyland.openarch.ecm.core.model.Repository.class)))
                  .withBean(LoginService.class, () -> new LoginServiceImpl(name -> () -> name))
                  .withBean("later", RepositoryContentInitializer.class, () -> new Initializer(20))
                  .withBean("earlier", RepositoryContentInitializer.class, () -> new Initializer(10))
                  .run(context -> {
                      assertThat(context).hasNotFailed();
                      assertThat(calls).containsExactly("10:default", "20:default");
                  });
        }
    }

    @Test
    void createsBeforeInitializingAndClosesOwnedRepositoriesAndPool() {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var created = new AtomicBoolean();
        var initialized = new AtomicBoolean();
        var services = new ArrayList<RepositoryService>();
        try (var transactions = imperativeTransactions()) {
            runner.withBean(Repository.class, () -> descriptor("default", () -> {
                created.set(true);
                return repository;
            })).withBean(LoginService.class, () -> new LoginServiceImpl(name -> () -> name))
              .withBean(RepositoryContentInitializer.class, () -> name -> {
                  assertThat(created).isTrue();
                  assertThat(name).isEqualTo("default");
                  assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                  initialized.set(true);
              }).run(context -> {
                  assertThat(context).hasNotFailed();
                  var service = context.getBean(RepositoryService.class);
                  assertThat(service).isNotInstanceOf(AutoCloseable.class);
                  services.add(service);
                  assertThat(initialized).isTrue();
                  assertThat(service.getRepository("default")).isSameAs(repository);
                  assertThat(service.getPool().isClosed()).isFalse();
                  assertThat(LoginContext.getCurrentPrincipal()).isNull();
              });
        }
        assertThat(services.getFirst().getPool().isClosed()).isTrue();
        verify(repository).shutdown();
    }

    @Test
    void keepsTransactionSessionsLocalToTheOwningRepositoryService() {
        var firstRepository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var secondRepository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var firstSession = mock(InternalSession.class);
        var secondSession = mock(InternalSession.class);
        when(firstRepository.getInternalSession()).thenReturn(firstSession);
        when(secondRepository.getInternalSession()).thenReturn(secondSession);
        when(firstSession.getRepositoryName()).thenReturn("default");
        when(secondSession.getRepositoryName()).thenReturn("default");
        var synchronizations = new ArrayList<Synchronization>();
        try (var transactions = imperativeTransactions()) {
            var first = service(List.of(descriptor("default", () -> firstRepository)));
            try {
                var second = service(List.of(descriptor("default", () -> secondRepository)));
                try {
                    transactions.when(TransactionHelper::isTransactionActiveOrMarkedRollback).thenReturn(true);
                    transactions.when(TransactionHelper::isTransactionActive).thenReturn(true);
                    transactions.when(() -> TransactionHelper.registerSynchronization(any(Synchronization.class)))
                                .thenAnswer(invocation -> {
                                    synchronizations.add(invocation.getArgument(0));
                                    return null;
                                });
                    first.start();
                    second.start();
                    assertThat(first.getSession("default")).isSameAs(firstSession);
                    assertThat(first.getSession("default")).isSameAs(firstSession);
                    assertThat(second.getSession("default")).isSameAs(secondSession);
                    assertThat(synchronizations).hasSize(2);
                    for (var synchronization : synchronizations) {
                        synchronization.beforeCompletion();
                        synchronization.afterCompletion(Status.STATUS_COMMITTED);
                    }
                    assertThat(first.getActiveSessionsCount()).isZero();
                    assertThat(second.getActiveSessionsCount()).isZero();
                    verify(firstSession).start();
                    verify(firstSession).end();
                    verify(firstSession).commit();
                    verify(secondSession).commit();
                } finally {
                    second.close();
                }
            } finally {
                first.close();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void stopClearsWorkerSessionsEvenWhenRepositoryShutdownFails(boolean failShutdown) throws Exception {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var session = mock(InternalSession.class);
        when(repository.getInternalSession()).thenReturn(session);
        when(session.getRepositoryName()).thenReturn("default");
        var failure = new IllegalStateException("shutdown failed");
        if (failShutdown) {
            doThrow(failure).when(repository).shutdown();
        }
        var synchronizations = new ArrayList<Synchronization>();
        try (var transactions = imperativeTransactions(); var worker = Executors.newSingleThreadExecutor()) {
            var service = service(List.of(descriptor("default", () -> repository)));
            try {
                service.start();
                worker.submit(() -> {
                    try (var workerTransactions = activeTransaction(synchronizations)) {
                        assertThat(service.getSession("default")).isSameAs(session);
                        assertThat(service.getSession("default")).isSameAs(session);
                    }
                }).get(10, TimeUnit.SECONDS);
                var cachedSessions = service.sessions.get("default");
                assertThat(cachedSessions).containsValue(session);
                if (failShutdown) {
                    assertThatThrownBy(service::stop).isSameAs(failure);
                } else {
                    service.stop();
                }
                assertThat(service.sessions).isEmpty();
                assertThat(cachedSessions).isEmpty();
                assertThat(service.getPool().isClosed()).isTrue();
            } finally {
                for (var synchronization : synchronizations) {
                    synchronization.beforeCompletion();
                    synchronization.afterCompletion(Status.STATUS_ROLLEDBACK);
                }
                service.close();
            }
        }
    }

    @Test
    void transactionCompletionOnAnotherThreadClearsTheBorrowingThreadsSession() throws Exception {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var session = mock(InternalSession.class);
        when(repository.getInternalSession()).thenReturn(session);
        when(session.getRepositoryName()).thenReturn("default");
        var synchronizations = new ArrayList<Synchronization>();
        try (var transactions = imperativeTransactions(); var worker = Executors.newSingleThreadExecutor()) {
            var service = service(List.of(descriptor("default", () -> repository)));
            try {
                service.start();
                for (int attempt = 0; attempt < 2; attempt++) {
                    worker.submit(() -> {
                        try (var workerTransactions = activeTransaction(synchronizations)) {
                            assertThat(service.getSession("default")).isSameAs(session);
                            assertThat(service.getSession("default")).isSameAs(session);
                        }
                    }).get(10, TimeUnit.SECONDS);
                    assertThat(synchronizations).hasSize(attempt + 1);
                    assertThat(service.getActiveSessionsCount()).isEqualTo(1);
                    var synchronization = synchronizations.get(attempt);
                    synchronization.beforeCompletion();
                    synchronization.afterCompletion(Status.STATUS_COMMITTED);
                    assertThat(service.getActiveSessionsCount()).isZero();
                    assertThat(service.sessions.get("default")).isEmpty();
                }
            } finally {
                service.close();
            }
        }
    }

    @Test
    void cleansUpFailedStartupWithoutMaskingItsOriginalError() {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        doThrow(new IllegalStateException("cleanup failed")).when(repository).shutdown();
        try (var transactions = imperativeTransactions()) {
            var service = service(List.of(descriptor("default", () -> repository), descriptor("failing", () -> {
                throw new IllegalStateException("creation failed");
            })));
            assertThatThrownBy(service::start).hasMessage("creation failed")
                                              .satisfies(error -> assertThat(error.getSuppressed())
                                                      .extracting(Throwable::getMessage).containsExactly("cleanup failed"));
            assertThat(service.getPool().isClosed()).isTrue();
            service.close();
            verify(repository).shutdown();
        }
    }

    @Test
    void rollbackInvalidatesTheSessionInsteadOfReturningItToThePool() {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var session = mock(InternalSession.class);
        when(repository.getInternalSession()).thenReturn(session);
        when(session.getRepositoryName()).thenReturn("default");
        var synchronizations = new ArrayList<Synchronization>();
        try (var transactions = imperativeTransactions()) {
            var service = service(List.of(descriptor("default", () -> repository)));
            try {
                transactions.when(TransactionHelper::isTransactionActiveOrMarkedRollback).thenReturn(true);
                transactions.when(TransactionHelper::isTransactionActive).thenReturn(true);
                transactions.when(() -> TransactionHelper.registerSynchronization(any(Synchronization.class)))
                            .thenAnswer(invocation -> {
                                synchronizations.add(invocation.getArgument(0));
                                return null;
                            });
                service.start();
                service.getSession("default");
                synchronizations.getFirst().beforeCompletion();
                synchronizations.getFirst().afterCompletion(Status.STATUS_ROLLEDBACK);
                verify(session).rollback();
                verify(session).destroy();
                assertThat(service.getActiveSessionsCount()).isZero();
                assertThat(service.getPool().getNumIdle()).isZero();
            } finally {
                service.close();
            }
        }
    }

    @Test
    void contentInitializationFailureClosesTheRepositoryAndRestoresSystemLogin() {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        try (var transactions = imperativeTransactions()) {
            runner.withBean(Repository.class, () -> descriptor("default", () -> repository))
                  .withBean(LoginService.class, () -> new LoginServiceImpl(name -> () -> name))
                  .withBean(RepositoryContentInitializer.class, () -> name -> {
                      throw new IllegalStateException("initialization failed");
                  }).run(context -> {
                      assertThat(context).hasFailed();
                      assertThat(context.getStartupFailure()).hasStackTraceContaining("initialization failed");
                      assertThat(LoginContext.getCurrentPrincipal()).isNull();
                  });
            verify(repository).shutdown();
        }
    }

    @Test
    void closesEveryRepositoryAndThePoolWhenBackendsThrowErrors() {
        var first = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var second = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var failure = new AssertionError("shutdown failed");
        doThrow(failure).when(first).shutdown();
        doThrow(failure).when(second).shutdown();
        try (var transactions = imperativeTransactions()) {
            var service = service(List.of(descriptor("default", () -> first), descriptor("second", () -> second)));
            service.start();
            assertThatThrownBy(service::close).isSameAs(failure);
            assertThat(service.getPool().isClosed()).isTrue();
            service.shutdown();
            verify(first).shutdown();
            verify(second).shutdown();
        }
    }

    @Test
    void bindsExistingCompoundDurationAndRejectsNonpositiveConfiguration() {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        try (var transactions = imperativeTransactions()) {
            runner.withBean(Repository.class, () -> descriptor("default", () -> repository))
                  .withPropertyValues("com.hyland.openarch.repository.cluster.start.duration=1m30s").run(context -> {
                      assertThat(context.getBean(RepositoryStartupProperties.class).getDuration())
                              .isEqualTo(Duration.ofSeconds(90));
                  });
            runner.withBean(Repository.class, () -> descriptor("default", () -> repository))
                  .withPropertyValues("com.hyland.openarch.repository.cluster.start.duration=0s").run(context -> {
                      assertThat(context).hasFailed();
                      assertThat(context.getStartupFailure()).hasStackTraceContaining(
                              "Repository cluster startup duration must be positive");
                  });
        }
    }

    @Test
    void backsOffForApplicationRepositoryServicesWithoutSkippingTheirAnnotatedLifecycle() {
        var supplied = mock(RepositoryService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(RepositoryServiceAutoConfiguration.class))
                                     .withBean(RepositoryService.class, () -> supplied).run(context -> {
                                         assertThat(context.getBean(RepositoryService.class)).isSameAs(supplied);
                                         verify(supplied).start();
                                         verify(supplied, never()).doInitRepositories();
                                         verify(supplied, never()).close();
                                         verifyNoMoreInteractions(supplied);
                                     });
        verify(supplied).close();
        verifyNoMoreInteractions(supplied);
    }

    private static MockedStatic<TransactionHelper> activeTransaction(List<Synchronization> synchronizations) {
        var transactions = imperativeTransactions();
        transactions.when(TransactionHelper::isTransactionActiveOrMarkedRollback).thenReturn(true);
        transactions.when(TransactionHelper::isTransactionActive).thenReturn(true);
        transactions.when(() -> TransactionHelper.registerSynchronization(any(Synchronization.class)))
                    .thenAnswer(invocation -> {
                        synchronizations.add(invocation.getArgument(0));
                        return null;
                    });
        return transactions;
    }

    private static MockedStatic<TransactionHelper> imperativeTransactions() {
        var transactions = mockStatic(TransactionHelper.class);
        transactions.when(() -> TransactionHelper.runInTransaction(any(Runnable.class))).thenAnswer(invocation -> {
            invocation.<Runnable> getArgument(0).run();
            return null;
        });
        return transactions;
    }

    private static Repository descriptor(String name, RepositoryFactory factory) {
        return new Repository(name, name, "default".equals(name), false, factory, new PoolConfiguration());
    }

    private static RepositoryService service(List<Repository> descriptors) {
        var manager = new RepositoryManagerImpl(descriptors);
        manager.start();
        return new RepositoryService(manager, new BasicClusterService(false, "node"), Duration.ofMinutes(1), List.of(),
                () -> new LoginContext(new LoginServiceImpl.SystemID(null)));
    }
}
