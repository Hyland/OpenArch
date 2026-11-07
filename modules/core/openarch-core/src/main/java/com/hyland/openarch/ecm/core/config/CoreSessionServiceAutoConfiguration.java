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
package com.hyland.openarch.ecm.core.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import io.dropwizard.metrics5.MetricRegistry;

import com.hyland.openarch.ecm.core.CoreSessionServices;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.CoreSessionServiceImpl;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.security.SecurityService;

@AutoConfiguration(before = LegacyCoreSessionServiceAutoConfiguration.class)
public class CoreSessionServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(CoreSessionService.class)
    static class DefaultCoreSessionConfiguration {

        @Bean
        @Lazy
        @ConditionalOnMissingBean(CoreSessionServices.class)
        CoreSessionServices coreSessionServices(RepositoryService repositories, SecurityService security,
                DocumentEnrichmentService enrichment, EventService events, ObjectProvider<TrashService> trash,
                MetricRegistry metrics) {
            return new CoreSessionServices(repositories, security, enrichment, events, trash::getObject, metrics);
        }

        @Bean
        @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
        CoreSessionServiceImpl coreSessionService(RepositoryManager manager, CoreSessionServices services) {
            return new CoreSessionServiceImpl(manager, services);
        }
    }
}
