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
package com.hyland.openarch.ecm.core.repository.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.repository.LegacyRepositoryService;
import com.hyland.openarch.ecm.core.repository.LegacyRepositoryRuntimeServices;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.repository.RepositoryContentInitializer;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import jakarta.transaction.TransactionManager;

@AutoConfiguration
@ImportAutoConfiguration(ImperativeTransactionAutoConfiguration.class)
public class RepositoryServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(RepositoryService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @EnableConfigurationProperties(RepositoryStartupProperties.class)
    static class DefaultRepositoryServiceConfiguration {
        @Bean(initMethod = "start", destroyMethod = "close")
        RepositoryService repositoryService(RepositoryManager manager, ClusterService cluster,
                RepositoryStartupProperties properties, ObjectProvider<RepositoryContentInitializer> initializers,
                ObjectProvider<LoginService> logins, TransactionManager transactions) {
            // The dependency initializes the helper facility before the service's start callback opens transactions.
            return new RepositoryService(manager, cluster, properties.getDuration(), initializers.orderedStream().toList(),
                    () -> logins.getObject().loginSystem());
        }

        @Bean
        SmartInitializingSingleton initializeRepositoryContents(RepositoryService service) {
            return service::initRepositories;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(RepositoryService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    static class CompatibilityRepositoryServiceConfiguration {

        @Bean(initMethod = "start", destroyMethod = "close")
        @Lazy
        LegacyRepositoryService legacyRepositoryService(RepositoryManager manager, ClusterService cluster,
                ObjectProvider<CoreSessionService> sessions) {
            return new LegacyRepositoryService(manager, cluster,
                    new CoreSessionAccess(sessions::getObject, LegacyRepositoryRuntimeServices::logins));
        }

        @Bean
        @Order(-100)
        ApplicationRunner initializeCompatibilityRepositoryContents(ObjectProvider<RepositoryService> service) {
            return arguments -> service.getObject().initRepositories();
        }
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<RepositoryService> legacyRepositoryServiceBinding(ObjectProvider<RepositoryService> service) {
        return new LegacyServiceBinding<>(RepositoryService.class, service::getObject);
    }
}
