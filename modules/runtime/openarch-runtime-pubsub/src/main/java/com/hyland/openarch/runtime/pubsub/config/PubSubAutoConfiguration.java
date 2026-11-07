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
package com.hyland.openarch.runtime.pubsub.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.pubsub.MemPubSubProvider;
import com.hyland.openarch.runtime.pubsub.PubSubProviderFactory;
import com.hyland.openarch.runtime.pubsub.PubSubService;
import com.hyland.openarch.runtime.pubsub.PubSubServiceImpl;

/** Publish/subscribe assembly with a replaceable provider factory and one lifecycle owner. */
@AutoConfiguration
public class PubSubAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(PubSubProviderFactory.class)
    public PubSubProviderFactory pubSubProviderFactory() {
        return MemPubSubProvider::new;
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @ConditionalOnMissingBean(PubSubService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public PubSubServiceImpl pubSubService(PubSubProviderFactory providerFactory) {
        return new PubSubServiceImpl(providerFactory::create);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @Lazy
    @ConditionalOnMissingBean(PubSubService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    PubSubServiceImpl legacyPubSubService(PubSubProviderFactory providerFactory) {
        return new PubSubServiceImpl(providerFactory::create);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<PubSubService> legacyPubSubServiceBinding(ObjectProvider<PubSubService> service) {
        return new LegacyServiceBinding<>(PubSubService.class, service::getObject);
    }

    @Bean
    @Order(-490)
    @ConditionalOnBean(name = "legacyPubSubService")
    ApplicationRunner legacyPubSubStartup(ObjectProvider<PubSubService> service) {
        return arguments -> service.getObject();
    }
}
