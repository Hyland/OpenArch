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

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.schema.types.resolver.DefaultObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverServiceImpl;

/** Owns resolver catalogs independently of native or XML schema assembly. */
@AutoConfiguration
public class ObjectResolverAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(ObjectResolverService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public DefaultObjectResolverService objectResolverService(ObjectProvider<ObjectResolverFactory> factories) {
        return new DefaultObjectResolverService(factories.stream().toList());
    }

    @Bean
    @ConditionalOnMissingBean(ObjectResolverService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    ObjectResolverService legacyObjectResolverService(ObjectProvider<ObjectResolverFactory> factories) {
        return new ObjectResolverServiceImpl(factories.stream().toList());
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<ObjectResolverService> legacyObjectResolverBinding(ObjectProvider<ObjectResolverService> service) {
        return new LegacyServiceBinding<>(ObjectResolverService.class, service::getObject);
    }
}
