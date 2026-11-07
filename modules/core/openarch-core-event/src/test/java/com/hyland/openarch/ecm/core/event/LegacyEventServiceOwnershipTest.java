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
package com.hyland.openarch.ecm.core.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.util.TestPropertyValues;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventContextImpl;
import com.hyland.openarch.ecm.core.event.impl.EventImpl;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.event.impl.EventBundleImpl;
import com.hyland.openarch.runtime.api.login.LoginContext;

class LegacyEventServiceOwnershipTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(EventServiceAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void bindingInitializesTheTypedCatalogOnceAndContextOwnsFinalShutdown() {
        var observed = new ArrayList<String>();
        var owner = new AtomicReference<EventServiceImpl>();
        runner.withBean(EventListenerDescriptor.class, () ->
                new EventListenerDescriptor("probe", 0, Set.of("accepted"), event -> observed.add(event.getName())))
                .run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanFactory().containsSingleton("legacyEventService")).isFalse();
            var binding = context.getBean(LegacyServiceBinding.class);
            var service = (EventServiceImpl) binding.resolve();
            owner.set(service);
            assertThat(service.isRunning()).isTrue();
            assertThat(binding.resolve()).isSameAs(service);
            context.getBean("initializeCompatibilityEvents", ApplicationRunner.class)
                    .run(new DefaultApplicationArguments());
            service.fireEvent(new EventImpl("ignored", new EventContextImpl()));
            service.fireEvent(new EventImpl("accepted", new EventContextImpl()));
            assertThat(observed).containsExactly("accepted");
            service.start();
            assertThat(service.isRunning()).isTrue();
        });
        assertThat(owner.get().isRunning()).isFalse();
        assertThatThrownBy(owner.get()::start).isInstanceOf(IllegalStateException.class)
                .hasMessage("Event service is closed");
    }

    @Test
    void overrideIsBoundWithoutInitializingCompatibilityDefaults() {
        var supplied = mock(EventService.class);
        runner.withBean(EventService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean("legacyEventService")
                    .doesNotHaveBean("initializeCompatibilityEvents");
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
        verifyNoInteractions(supplied);
    }

    @Test
    void duplicateTypedListenersFailExplicitlyOnCompatibilityStartup() {
        runner.withBean("first", EventListenerDescriptor.class,
                () -> new EventListenerDescriptor("duplicate", 0, null, event -> { }))
                .withBean("second", EventListenerDescriptor.class,
                () -> new EventListenerDescriptor("duplicate", 0, null, event -> { })).run(context -> {
            assertThat(context).hasNotFailed();
            assertThatThrownBy(() -> context.getBean("initializeCompatibilityEvents", ApplicationRunner.class)
                    .run(new DefaultApplicationArguments())).hasStackTraceContaining("duplicate");
        });
    }

    @Test
    void shutdownTimeoutReadsOnlyTheReceivingEnvironmentAtUse() {
        runner.withPropertyValues("com.hyland.openarch.ecm.core.event.shutdown.timeoutMillis=42").run(context -> {
            var service = context.getBean(LegacyEventServiceImpl.class);
            assertThat(service.getShutdownTimeoutMillis()).isEqualTo(42);
            TestPropertyValues.of(
                    "com.hyland.openarch.ecm.core.event.shutdown.timeoutMillis=43")
                    .applyTo(context.getEnvironment());
            assertThat(service.getShutdownTimeoutMillis()).isEqualTo(43);
        });
        runner.run(context ->
                assertThat(context.getBean(LegacyEventServiceImpl.class).getShutdownTimeoutMillis()).isEqualTo(5000));
    }

    @Test
    void postCommitEventsUseLateReceivingSessionsButSessionlessEventsNeedNoOwner() {
        var received = new AtomicReference<CoreSession>();
        var handled = new CountDownLatch(2);
        var access = mock(CoreSessionAccess.class);
        var login = mock(LoginContext.class);
        var original = mock(CoreSession.class);
        var system = mock(CoreSession.class);
        var principal = mock(RepositoryPrincipal.class);
        when(original.getRepositoryName()).thenReturn("repo");
        when(principal.getActingId()).thenReturn("acting");
        when(access.loginSystem()).thenReturn(login);
        when(access.getSystemSession("repo", "acting")).thenReturn(system);
        runner.withPropertyValues("com.hyland.openarch.runtime.testing=true")
                .withBean(EventListenerDescriptor.class, () -> new EventListenerDescriptor("post", 0, null,
                        (PostCommitEventListener) bundle -> {
                            received.set(bundle.peek().getContext().getCoreSession());
                            handled.countDown();
                        }, null, null, false)).run(context -> {
            var service = context.getBean(EventService.class);
            var generic = new EventBundleImpl();
            generic.push(new EventImpl("generic", new EventContextImpl()));
            service.fireEventBundle(generic);
            assertThat(handled.getCount()).isEqualTo(1);
            assertThat(received.get()).isNull();
            verifyNoInteractions(access);
            context.getBeanFactory().registerSingleton("receivingCoreSessionAccess", access);
            var scoped = new EventBundleImpl();
            scoped.push(new EventImpl("scoped", new EventContextImpl(original, principal)));
            service.fireEventBundle(scoped);
            assertThat(handled.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(received.get()).isSameAs(system);
            verify(access).getSystemSession("repo", "acting");
            verify(login).close();
        });
    }
}
