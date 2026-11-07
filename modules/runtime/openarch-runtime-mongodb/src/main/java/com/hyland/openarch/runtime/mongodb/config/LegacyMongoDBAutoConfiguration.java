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
package com.hyland.openarch.runtime.mongodb.config;

import jakarta.transaction.TransactionManager;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.config.RepositoryTransactionAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBComponent;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

/** Spring-owned compatibility connection with validated receiving-context configuration. */
@AutoConfiguration(after = { RepositoryTransactionAutoConfiguration.class, ImperativeTransactionAutoConfiguration.class },
        beforeName = "com.hyland.openarch.ecm.core.mongodb.kv.config.MongoDBKeyValueAutoConfiguration")
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacyMongoDBAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(MongoDBConnectionService.class)
    @EnableConfigurationProperties(RepositoryMongoDBProperties.class)
    static class DefaultCompatibilityMongoDBConfiguration {

        @Bean(initMethod = "start", destroyMethod = "close")
        @Lazy
        MongoDBComponent legacyMongoDBConnectionService(RepositoryMongoDBProperties properties,
                TransactionManager transactionManager) {
            return new MongoDBComponent(properties.toConnectionConfig(), transactionManager);
        }
    }

    @Bean
    LegacyServiceBinding<MongoDBConnectionService> legacyMongoDBConnectionBinding(
            ObjectProvider<MongoDBConnectionService> service) {
        return new LegacyServiceBinding<>(MongoDBConnectionService.class, service::getObject);
    }

    @Bean
    @Order(-600)
    @ConditionalOnBean(name = "legacyMongoDBConnectionService")
    ApplicationRunner legacyMongoDBStartup(ObjectProvider<MongoDBConnectionService> service) {
        return arguments -> service.getObject();
    }
}
