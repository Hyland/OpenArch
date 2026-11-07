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
package com.hyland.openarch.ecm.core.event.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.event.LegacyEventServiceImpl;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.EventServiceImpl;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.event.impl.EventListenerList;
import com.hyland.openarch.ecm.core.event.impl.PostCommitEventExecutor;

@AutoConfiguration
public class EventServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(EventService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @EnableConfigurationProperties(EventExecutionProperties.class)
    static class DefaultEventServiceConfiguration {

        @Bean(initMethod = "start", destroyMethod = "close")
        EventServiceImpl eventService(ObjectProvider<EventListenerDescriptor> listeners, EventExecutionProperties policy,
                ObjectProvider<CoreSessionAccess> sessions) {
            var catalog = new EventListenerList(listeners.orderedStream().toList());
            var executor = new PostCommitEventExecutor(policy.tx().postCommitExecutor().timeoutMs(),
                    Math.multiplyExact(policy.tx().bulkExecutor().timeout(), 1000), sessions::getObject);
            return new EventServiceImpl(catalog, executor, policy.shutdown().timeoutMillis());
        }

        @Bean
        SmartLifecycle eventServiceLifecycle(EventServiceImpl service) {
            return new SmartLifecycle() {
                @Override
                public void start() {
                    service.start();
                }

                @Override
                public void stop() {
                    service.stop();
                }

                @Override
                public boolean isRunning() {
                    return service.isRunning();
                }

                @Override
                public int getPhase() {
                    // Stop after late-phase task consumers, but before dependent beans are destroyed.
                    return 0;
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(EventService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    static class CompatibilityEventServiceConfiguration {

        @Bean(initMethod = "start", destroyMethod = "close")
        @Lazy
        LegacyEventServiceImpl legacyEventService(ObjectProvider<EventListenerDescriptor> listeners,
                Environment environment, ObjectProvider<CoreSessionAccess> sessions) {
            return new LegacyEventServiceImpl(new EventListenerList(listeners.orderedStream().toList()),
                    environment, sessions::getObject);
        }

        @Bean
        @Order(-190)
        ApplicationRunner initializeCompatibilityEvents(ObjectProvider<EventService> events) {
            return arguments -> events.getObject();
        }
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<EventService> legacyEventServiceBinding(ObjectProvider<EventService> events) {
        return new LegacyServiceBinding<>(EventService.class, events::getObject);
    }
}
