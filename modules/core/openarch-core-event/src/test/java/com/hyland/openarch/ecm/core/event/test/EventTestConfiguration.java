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
package com.hyland.openarch.ecm.core.event.test;

import static org.mockito.Mockito.mock;

import java.util.Set;

import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistration;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import(ImperativeTransactionAutoConfiguration.class)
@ImportAutoConfiguration(EventServiceAutoConfiguration.class)
public class EventTestConfiguration {

    @Bean
    CoreSessionAccess sessions() {
        return mock(CoreSessionAccess.class);
    }

    @Bean
    DummyPostCommitEventListener probe() {
        return new DummyPostCommitEventListener();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "test.listener.mode", havingValue = "async")
    static class Async {
        @Bean
        EventListenerRegistration postCommit(DummyPostCommitEventListener probe) {
            return new EventListenerRegistration("testPostCommit", 0, Set.of("testasync"), probe, null, null, false);
        }

        @Bean
        EventListenerRegistration inline() {
            return new EventListenerRegistration("inlineListener", 0, null, new DummyInlineListener());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "test.listener.mode", havingValue = "postcommit")
    static class PostCommit {
        @Bean
        EventListenerRegistration first(DummyPostCommitEventListener probe) {
            return new EventListenerRegistration("testPostCommit1", 0, Set.of("testsyncpostcommit"),
                    probe, null, null, false);
        }

        @Bean
        EventListenerRegistration second(DummyPostCommitEventListener probe) {
            return new EventListenerRegistration("testPostCommit2", 1, Set.of("testsyncpostcommit"),
                    probe, null, null, false);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "test.listener.mode", havingValue = "rollback")
    static class Rollback {
        @Bean
        EventListenerRegistration rollback() {
            return new EventListenerRegistration("testRollbackListener", 0, Set.of("markRollback"), new RollbackListener());
        }
    }
}
