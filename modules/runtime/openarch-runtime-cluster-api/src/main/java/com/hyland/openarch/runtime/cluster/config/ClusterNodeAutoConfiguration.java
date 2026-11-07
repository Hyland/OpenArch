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
package com.hyland.openarch.runtime.cluster.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.cluster.LegacyClusterApiRuntimeServices;
import com.hyland.openarch.runtime.cluster.BasicClusterService;
import com.hyland.openarch.runtime.cluster.ClusterService;

/** Explicit native community node assembly; distributed coordination remains an enterprise implementation. */
@AutoConfiguration
@EnableConfigurationProperties(ClusterNodeProperties.class)
public class ClusterNodeAutoConfiguration {

    @Bean(initMethod = "start")
    @ConditionalOnMissingBean(ClusterService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public BasicClusterService clusterService(ClusterNodeProperties properties) {
        return new BasicClusterService(properties.enabled(), properties.id());
    }

    @Bean(initMethod = "start")
    @Lazy
    @ConditionalOnMissingBean(ClusterService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    BasicClusterService legacyBasicClusterService() {
        return LegacyClusterApiRuntimeServices.createBasicClusterService();
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<ClusterService> legacyClusterServiceBinding(ObjectProvider<ClusterService> service) {
        return new LegacyServiceBinding<>(ClusterService.class, service::getObject);
    }

    @Bean
    @Order(BasicClusterService.APPLICATION_STARTED_ORDER)
    @ConditionalOnBean(name = "legacyBasicClusterService")
    ApplicationRunner legacyBasicClusterStartup(ObjectProvider<ClusterService> service) {
        return arguments -> service.getObject();
    }
}
