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
package com.hyland.openarch.runtime.springboot.config;

import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.springboot.framework.SpringRuntimeServiceProvider;
import com.hyland.openarch.runtime.services.event.EventService;
import com.hyland.openarch.runtime.services.event.ListenerDescriptor;
import com.hyland.openarch.runtime.trackers.files.LegacyFileEventTracker;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ApplicationContext;
import org.springframework.boot.context.event.ApplicationReadyEvent;

@Configuration(proxyBeanMethods = false)
public class LegacyRuntimeServicesConfiguration {

    @Bean
    @ConditionalOnMissingBean(EventService.class)
    public EventService legacyRuntimeEventService(ObjectProvider<ListenerDescriptor> listeners) {
        return new EventService(listeners.orderedStream().toList());
    }

    @Bean(initMethod = "activate", destroyMethod = "close")
    @ConditionalOnMissingBean(LegacyFileEventTracker.class)
    public LegacyFileEventTracker legacyFileEventTracker(EventService events,
            @Value("${openarch.runtime.files.track-threads:false}") boolean trackThreads) {
        return new LegacyFileEventTracker(events, trackThreads);
    }

    @Bean
    public ApplicationListener<ApplicationReadyEvent> legacyFileTrackerReady(LegacyFileEventTracker files,
            ApplicationContext context) {
        return event -> {
            if (event.getApplicationContext() == context) {
                files.start();
            }
        };
    }

    @Bean
    public LegacyServiceBinding<EventService> legacyRuntimeEventBinding(ObjectProvider<EventService> events,
            LegacyFileEventTracker files) {
        return new LegacyServiceBinding<>(EventService.class, events::getObject);
    }

    @Bean
    public SpringRuntimeServiceProvider springRuntimeServiceProvider(ObjectProvider<LegacyServiceBinding<?>> bindings) {
        return new SpringRuntimeServiceProvider(Map.of(), bindings.orderedStream().toList());
    }
}
