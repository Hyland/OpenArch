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
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.LegacySchemaRuntimeServices;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.TypeServiceImpl;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;

/** Defers compatibility configuration acquisition until the legacy runtime has registered its services. */
@AutoConfiguration(after = ObjectResolverAutoConfiguration.class)
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacySchemaAutoConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    @Lazy
    @ConditionalOnMissingBean(TypeService.class)
    TypeServiceImpl legacyTypeService(ObjectProvider<ContentModelResource> resources,
            ObjectProvider<ConfigurationService> configurationServices, ObjectResolverService objectResolvers) {
        return new TypeServiceImpl(resources.stream().toList(),
                configurationServices.getIfAvailable(LegacySchemaRuntimeServices::configuration), objectResolvers);
    }

    @Bean
    LegacyServiceBinding<TypeService> legacyTypeServiceBinding(ObjectProvider<TypeService> service) {
        return new LegacyServiceBinding<>(TypeService.class, service::getObject);
    }

    @Bean
    @ConditionalOnBean(name = "legacyTypeService")
    ApplicationRunner legacyTypeServiceStartup(ObjectProvider<TypeService> service) {
        return arguments -> service.getObject();
    }
}
