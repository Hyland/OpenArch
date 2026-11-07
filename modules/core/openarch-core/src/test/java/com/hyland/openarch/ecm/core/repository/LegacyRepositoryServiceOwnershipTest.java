package com.hyland.openarch.ecm.core.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.config.RepositoryServiceAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.cluster.BasicClusterService;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class LegacyRepositoryServiceOwnershipTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("openarch.runtime.mode=legacy")
            .withConfiguration(AutoConfigurations.of(RepositoryManagerAutoConfiguration.class,
                    RepositoryServiceAutoConfiguration.class))
            .withBean(ClusterService.class, () -> new BasicClusterService(false, "node"));

    @Test
    void startsOnFirstConsumerAfterBackendRegistrationAndClosesWithTheContext() {
        var repository = mock(com.hyland.openarch.ecm.core.model.Repository.class);
        var creations = new AtomicInteger();
        try (var transactions = mockStatic(TransactionHelper.class);
                var framework = mockStatic(Framework.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(any(Runnable.class))).thenAnswer(invocation -> {
                invocation.<Runnable>getArgument(0).run();
                return null;
            });
            runner.run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBeanFactory().containsSingleton("legacyRepositoryService")).isFalse();
                var binding = (LegacyServiceBinding<?>) context.getBean("legacyRepositoryServiceBinding");
                framework.verifyNoInteractions();
                var manager = context.getBean(RepositoryManager.class);
                RepositoryFactory factory = () -> {
                    creations.incrementAndGet();
                    return repository;
                };
                manager.addRepository(new Repository("default", "Default", true, false, factory,
                        new PoolConfiguration()));
                var service = (RepositoryService) binding.resolve();
                assertThat(service.getRepository("default")).isSameAs(repository);
                assertThat(service.getPool().isClosed()).isFalse();
                context.getBean("initializeCompatibilityRepositoryContents", ApplicationRunner.class).run(null);
                assertThat(binding.resolve()).isSameAs(service);
                assertThat(creations.get()).isEqualTo(1);
            });
        }
        verify(repository).shutdown();
    }

    @Test
    void applicationOverridesAreBoundWithoutDefaultInitialization() {
        var supplied = mock(RepositoryService.class);
        runner.withBean("suppliedRepositoryService", RepositoryService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(RepositoryService.class);
            assertThat(context).doesNotHaveBean("legacyRepositoryService")
                    .doesNotHaveBean("initializeCompatibilityRepositoryContents");
            var binding = (LegacyServiceBinding<?>) context.getBean("legacyRepositoryServiceBinding");
            assertThat(binding.resolve()).isSameAs(supplied);
        });
    }

    @Test
    void firstConsumerStartupFailureIsPropagatedWithoutPublishingAnOwner() {
        try (var transactions = mockStatic(TransactionHelper.class);
                var framework = mockStatic(Framework.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(any(Runnable.class))).thenAnswer(invocation -> {
                invocation.<Runnable>getArgument(0).run();
                return null;
            });
            runner.run(context -> {
                RepositoryFactory factory = () -> {
                    throw new IllegalStateException("backend startup failed");
                };
                context.getBean(RepositoryManager.class).addRepository(
                        new Repository("default", "Default", true, false, factory, new PoolConfiguration()));
                var binding = (LegacyServiceBinding<?>) context.getBean("legacyRepositoryServiceBinding");
                assertThatThrownBy(binding::resolve).hasStackTraceContaining("backend startup failed");
                assertThat(context.getBeanFactory().containsSingleton("legacyRepositoryService")).isFalse();
            });
        }
    }

    @Test
    void initializationUsesTheInjectedSessionAndRestoresTheCallerOnHandlerFailure() {
        var sessions = mock(CoreSessionService.class);
        var session = mock(CoreSession.class);
        when(sessions.createCoreSession("default", new SystemPrincipal())).thenReturn(session);
        var handler = mock(RepositoryInitializationHandler.class);
        var principal = mock(RepositoryPrincipal.class);
        var logins = new LoginServiceImpl(name -> () -> name);
        try (var transactions = mockStatic(TransactionHelper.class);
                var framework = mockStatic(Framework.class);
                var handlers = mockStatic(RepositoryInitializationHandler.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(any(Runnable.class))).thenAnswer(invocation -> {
                invocation.<Runnable>getArgument(0).run();
                return null;
            });
            framework.when(() -> Framework.getService(LoginService.class)).thenReturn(logins);
            handlers.when(RepositoryInitializationHandler::getInstance).thenReturn(null);
            runner.withBean(CoreSessionService.class, () -> sessions)
                  .withBean(Repository.class, () -> new Repository("default", "Default", true, false,
                          (RepositoryFactory) () -> mock(com.hyland.openarch.ecm.core.model.Repository.class),
                          new PoolConfiguration())).run(context -> {
                      var service = context.getBean(RepositoryService.class);
                      service.initRepositories();
                      verifyNoInteractions(sessions);
                      framework.verify(() -> Framework.getService(LoginService.class), org.mockito.Mockito.never());
                      handlers.when(RepositoryInitializationHandler::getInstance).thenReturn(handler);
                      try (var caller = new LoginContext(principal)) {
                          service.initRepositories();
                          verify(handler).initializeRepository(session);
                          assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
                          doThrow(new IllegalStateException("handler failed")).when(handler).initializeRepository(session);
                          assertThatThrownBy(service::initRepositories).hasMessage("handler failed");
                          assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
                      }
                      assertThat(LoginContext.getCurrentPrincipal()).isNull();
                  });
        }
    }
}
