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

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.config.RepositoryTransactionAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBComponent;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

/**
 * Native MongoDB infrastructure. The connection service is the single client owner and uses the
 * application's JTA manager, not an independent MongoDB transaction manager.
 */
@AutoConfiguration(after = { RepositoryTransactionAutoConfiguration.class, ImperativeTransactionAutoConfiguration.class })
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
@ConditionalOnMissingBean(MongoDBConnectionService.class)
@EnableConfigurationProperties(RepositoryMongoDBProperties.class)
public class RepositoryMongoDBAutoConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    public MongoDBComponent mongoDBConnectionService(RepositoryMongoDBProperties properties,
            TransactionManager transactionManager) {
        return new MongoDBComponent(properties.toConnectionConfig(), transactionManager);
    }
}
