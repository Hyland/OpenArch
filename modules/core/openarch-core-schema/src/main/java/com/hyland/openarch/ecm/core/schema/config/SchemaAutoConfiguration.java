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
package com.hyland.openarch.ecm.core.schema.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.TypeServiceImpl;
import com.hyland.openarch.ecm.core.schema.types.resolver.DefaultObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;

/** Explicit native schema assembly. Model resources and resolver factories are contributions from owning modules. */
@AutoConfiguration(after = ConfigurationPersistenceAutoConfiguration.class)
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
public class SchemaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(ObjectResolverService.class)
    public DefaultObjectResolverService objectResolverService(ObjectProvider<ObjectResolverFactory> factories) {
        return new DefaultObjectResolverService(factories.stream().toList());
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @ConditionalOnMissingBean(TypeService.class)
    public TypeServiceImpl typeService(ObjectProvider<ContentModelResource> resources,
            ConfigurationService configurationService, ObjectResolverService objectResolverService) {
        return new TypeServiceImpl(resources.stream().toList(), configurationService, objectResolverService);
    }
}
