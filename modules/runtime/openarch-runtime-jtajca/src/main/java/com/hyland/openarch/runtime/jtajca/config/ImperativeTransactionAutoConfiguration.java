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
package com.hyland.openarch.runtime.jtajca.config;

import jakarta.transaction.TransactionManager;
import jakarta.transaction.UserTransaction;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.apache.geronimo.transaction.manager.TransactionManagerImpl;

import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.runtime.jtajca.LegacyTransactionRuntimeServices;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;

import io.dropwizard.metrics5.MetricRegistry;

/** Explicit native ownership for existing TransactionHelper/TransactionFilter users; no transaction policy redesign. */
@AutoConfiguration(before = RepositoryTransactionAutoConfiguration.class)
@ConditionalOnMissingBean({ TransactionManager.class, UserTransaction.class, PlatformTransactionManager.class })
@EnableConfigurationProperties(RepositoryTransactionProperties.class)
@ImportAutoConfiguration(MetricsRegistryAutoConfiguration.class)
public class ImperativeTransactionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(MetricRegistry.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    public MetricRegistry legacyImperativeMetricRegistry() {
        return LegacyTransactionRuntimeServices.getMetricRegistry();
    }

    @Bean(destroyMethod = "close")
    public ImperativeTransactionFacility imperativeTransactionFacility(RepositoryTransactionProperties properties,
            MetricRegistry metrics) {
        return ImperativeTransactionFacility.open(properties.transactionTimeout(), metrics);
    }

    @Bean(destroyMethod = "")
    public TransactionManagerImpl imperativeTransactionManager(ImperativeTransactionFacility facility) {
        if (facility.transactionManager() instanceof TransactionManagerImpl manager) {
            return manager;
        }
        throw new IllegalStateException("The existing imperative facility must use the repository transaction manager");
    }

    @Bean(destroyMethod = "")
    // Geronimo also implements UserTransaction; retain the existing wrapper's metrics and tracing facade.
    @Primary
    public UserTransaction imperativeUserTransaction(ImperativeTransactionFacility facility) {
        return facility.userTransaction();
    }
}
