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
package com.hyland.openarch.ecm.core.event.raiser;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_BLOB_MODIFIED;
import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_UPDATED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentNotFoundException;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.config.DocumentEventRaiserAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;

class DocumentEventRaiserAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(EventServiceAutoConfiguration.class, DocumentEventRaiserAutoConfiguration.class))
            .withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.osgi",
                    "com.hyland.openarch.runtime.api", "com.hyland.openarch.runtime.model"));

    @Test
    void assemblesDefaultContributionsAndSendsThroughTheNativeEventService() {
        runner.withUserConfiguration(Fixture.class).run(context -> {
            var state = context.getBean(State.class);
            context.getBean(DocumentEventRaiserService.class).raiseEvent(input(state));
            assertThat(state.events).extracting(Event::getName).containsExactly(DOCUMENT_UPDATED, DOCUMENT_BLOB_MODIFIED);
            assertThat(state.events.getFirst().getContext().getProperty("kind")).isEqualTo("property");
            assertThat(state.events.getLast().getContext().getProperty("kind")).isEqualTo("blob");
            assertThat(state.events).extracting(Event::getTime).doesNotContainNull();
        });
    }

    @Test
    void permitsNamedReplacementOfADefaultRaiser() {
        runner.withUserConfiguration(Fixture.class, Replacement.class).run(context -> {
            var state = context.getBean(State.class);
            context.getBean(DocumentEventRaiserService.class).raiseEvent(input(state));
            assertThat(state.replaced).isTrue();
            assertThat(state.events).extracting(Event::getName).containsExactly(DOCUMENT_BLOB_MODIFIED);
        });
    }

    @Test
    void backsOffWithoutRequiringASenderForAnApplicationService() {
        var supplied = mock(DocumentEventRaiserService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(DocumentEventRaiserAutoConfiguration.class))
                                     .withBean(DocumentEventRaiserService.class, () -> supplied).run(context -> {
                                         assertThat(context.getBean(DocumentEventRaiserService.class)).isSameAs(supplied);
                                         assertThat(context).doesNotHaveBean(DocumentUpdatedEventRaiser.class);
                                     });
    }

    private static DocumentEventRaiserContext input(State state) {
        return new DocumentEventRaiserContext(state.session, null,
                Map.of("doc", Map.of("kind", "property")), Map.of("blob", Map.of("kind", "blob")),
                Set.of("doc", "missing"), null, null, null);
    }

    static class State {
        final CoreSession session = mock(CoreSession.class);
        final List<Event> events = new ArrayList<>();
        boolean replaced;
    }

    @Configuration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        State state() {
            var state = new State();
            when(state.session.getRepositoryName()).thenReturn("default");
            when(state.session.getDocument(new IdRef("doc"))).thenReturn(mock(DocumentModel.class));
            when(state.session.getDocument(new IdRef("blob"))).thenReturn(mock(DocumentModel.class));
            when(state.session.getDocument(new IdRef("missing")))
                    .thenThrow(new DocumentNotFoundException("missing"));
            return state;
        }

        @Bean
        DocumentEventSenderService sender(EventService events, State state) {
            return new DocumentEventSenderServiceImpl(events, name -> {
                assertThat(name).isEqualTo("default");
                return state.session;
            });
        }

        @Bean
        EventListenerDescriptor observer(State state) {
            return new EventListenerDescriptor("observer", 0, null, event -> {
                state.events.add(event);
                event.setInline(true);
            });
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class Replacement {
        @Bean
        @Order(0)
        DocumentEventRaiser documentUpdatedEventRaiser(State state) {
            return context -> state.replaced = true;
        }
    }
}
