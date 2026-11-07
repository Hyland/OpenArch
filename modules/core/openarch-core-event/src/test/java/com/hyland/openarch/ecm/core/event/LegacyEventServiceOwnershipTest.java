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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventContextImpl;
import com.hyland.openarch.ecm.core.event.impl.EventImpl;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.event.impl.EventListenerList;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistry;

class LegacyEventServiceOwnershipTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EventServiceAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void bindingInitializesTheRetainedCatalogOnceAndContextOwnsFinalShutdown() {
        var observed = new ArrayList<String>();
        var registry = mock(EventListenerRegistry.class);
        when(registry.getListeners()).thenReturn(new EventListenerList(List.of(
                new EventListenerDescriptor("probe", 0, Set.of("accepted"), event -> observed.add(event.getName())))));
        var owner = new AtomicReference<EventServiceImpl>();
        try (var legacy = mockStatic(LegacyEventRuntimeServices.class)) {
            legacy.when(() -> LegacyEventRuntimeServices.extensionRegistry(EventServiceImpl.NAME,
                    EventServiceImpl.EVENT_LISTENER_XP)).thenReturn(registry);
            runner.run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBeanFactory().containsSingleton("legacyEventService")).isFalse();
                verifyNoInteractions(registry);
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
    }

    @Test
    void overrideIsBoundWithoutInitializingCompatibilityDefaults() {
        var supplied = mock(EventService.class);
        try (var legacy = mockStatic(LegacyEventRuntimeServices.class)) {
            runner.withBean(EventService.class, () -> supplied).run(context -> {
                assertThat(context).hasNotFailed().doesNotHaveBean("legacyEventService")
                        .doesNotHaveBean("initializeCompatibilityEvents");
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
            });
            legacy.verifyNoInteractions();
        }
        verifyNoInteractions(supplied);
    }

    @Test
    void missingRetainedCatalogFailsExplicitlyOnCompatibilityStartup() {
        try (var legacy = mockStatic(LegacyEventRuntimeServices.class)) {
            legacy.when(() -> LegacyEventRuntimeServices.extensionRegistry(EventServiceImpl.NAME,
                    EventServiceImpl.EVENT_LISTENER_XP)).thenThrow(new IllegalArgumentException("Missing event catalog"));
            runner.run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilityEvents", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments())).hasStackTraceContaining("Missing event catalog");
            });
        }
    }
}
