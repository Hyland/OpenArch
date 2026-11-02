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
package com.hyland.openarch.ecm.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.api.DocumentEnricher;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentContext;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.config.DocumentEnrichmentAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;

class DocumentEnrichmentAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(DocumentEnrichmentAutoConfiguration.class));

    @Test
    void invokesHandlersInSpringOrder() {
        runner.withUserConfiguration(Handlers.class).run(context -> {
            var service = context.getBean(DocumentEnrichmentService.class);
            var state = context.getBean(State.class);
            var input = mock(DocumentEnrichmentContext.class);
            service.enrichOnCreate(input);
            service.enrichOnUpdate(input);
            assertThat(state.events).containsExactly("earlier:create", "later:create", "earlier:update", "later:update");
            assertThat(Framework.isInitialized()).isFalse();
        });
    }

    @Test
    void preservesFailurePropagationAndStopsAtTheFailingHandler() {
        runner.withUserConfiguration(Handlers.class).run(context -> {
            var state = context.getBean(State.class);
            state.fail = true;
            assertThatThrownBy(() -> context.getBean(DocumentEnrichmentService.class)
                                           .enrichOnCreate(mock(DocumentEnrichmentContext.class)))
                    .isInstanceOf(IllegalStateException.class).hasMessage("enrichment failed");
            assertThat(state.events).containsExactly("earlier:create");
        });
    }

    @Test
    void permitsAnEmptyHandlerList() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(DocumentEnrichmentService.class);
            context.getBean(DocumentEnrichmentService.class).enrichOnCreate(mock(DocumentEnrichmentContext.class));
            assertThat(Framework.isInitialized()).isFalse();
        });
    }

    @Test
    void retainsConfiguredHandlersAcrossServiceRestart() {
        runner.withUserConfiguration(Handlers.class).run(context -> {
            var service = context.getBean(DocumentEnrichmentComponent.class);
            var state = context.getBean(State.class);
            var input = mock(DocumentEnrichmentContext.class);
            service.stop();
            service.enrichOnCreate(input);
            assertThat(state.events).isEmpty();
            service.start();
            service.enrichOnCreate(input);
            assertThat(state.events).containsExactly("earlier:create", "later:create");
        });
    }

    @Test
    void preservesAnApplicationEnrichmentService() {
        var supplied = mock(DocumentEnrichmentService.class);
        runner.withBean(DocumentEnrichmentService.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(DocumentEnrichmentService.class);
            assertThat(context.getBean(DocumentEnrichmentService.class)).isSameAs(supplied);
        });
    }

    static class State {
        final List<String> events = new ArrayList<>();
        boolean fail;
    }

    @Configuration(proxyBeanMethods = false)
    static class Handlers {

        @Bean
        State state() {
            return new State();
        }

        @Bean
        @Order(20)
        DocumentEnricher later(State state) {
            return new DocumentEnricher() {
                @Override
                public void onCreate(DocumentEnrichmentContext context) {
                    state.events.add("later:create");
                }

                @Override
                public void onUpdate(DocumentEnrichmentContext context) {
                    state.events.add("later:update");
                }
            };
        }

        @Bean
        @Order(10)
        DocumentEnricher earlier(State state) {
            return new DocumentEnricher() {
                @Override
                public void onCreate(DocumentEnrichmentContext context) {
                    state.events.add("earlier:create");
                    if (state.fail) {
                        throw new IllegalStateException("enrichment failed");
                    }
                }

                @Override
                public void onUpdate(DocumentEnrichmentContext context) {
                    state.events.add("earlier:update");
                }
            };
        }
    }
}
