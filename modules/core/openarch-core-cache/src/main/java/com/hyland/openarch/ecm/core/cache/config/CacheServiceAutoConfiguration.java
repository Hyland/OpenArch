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
package com.hyland.openarch.ecm.core.cache.config;

import java.util.ArrayList;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.cache.CacheConfiguration;
import com.hyland.openarch.ecm.core.cache.CacheDescriptor;
import com.hyland.openarch.ecm.core.cache.CacheService;
import com.hyland.openarch.ecm.core.cache.CacheServiceImpl;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.PubSubService;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

import io.dropwizard.metrics5.MetricRegistry;

/** Spring cache assembly, preserving the module's existing default cache properties. */
@AutoConfiguration(after = { MetricsRegistryAutoConfiguration.class, PubSubAutoConfiguration.class })
@EnableConfigurationProperties(CacheProperties.class)
public class CacheServiceAutoConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    @ConditionalOnMissingBean(CacheService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public CacheServiceImpl cacheService(ObjectProvider<CacheConfiguration> configurations, CacheProperties properties,
            ClusterService clusterService, PubSubService pubSubService, MetricRegistry metricRegistry) {
        return createService(configurations, properties, clusterService, pubSubService, metricRegistry);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @Lazy
    @ConditionalOnMissingBean(CacheService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    CacheServiceImpl legacyCacheService(ObjectProvider<CacheConfiguration> configurations, CacheProperties properties,
            ClusterService clusterService, PubSubService pubSubService, MetricRegistry metricRegistry) {
        return createService(configurations, properties, clusterService, pubSubService, metricRegistry);
    }

    private CacheServiceImpl createService(ObjectProvider<CacheConfiguration> configurations, CacheProperties properties,
            ClusterService clusterService, PubSubService pubSubService, MetricRegistry metricRegistry) {
        var definitions = new ArrayList<>(configurations.stream().toList());
        if (definitions.stream().noneMatch(definition -> CacheServiceImpl.DEFAULT_CACHE_ID.equals(definition.name()))) {
            definitions.add(new CacheConfiguration(CacheServiceImpl.DEFAULT_CACHE_ID, properties.ttl(),
                    Map.of(CacheDescriptor.OPTION_MAX_SIZE, Integer.toString(properties.maxSize()),
                            CacheDescriptor.OPTION_CONCURRENCY_LEVEL, Integer.toString(properties.concurrencyLevel()))));
        }
        return new CacheServiceImpl(definitions, clusterService, pubSubService, metricRegistry);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<CacheService> legacyCacheServiceBinding(ObjectProvider<CacheService> service) {
        return new LegacyServiceBinding<>(CacheService.class, service::getObject);
    }

    @Bean
    @Order(-450)
    @ConditionalOnBean(name = "legacyCacheService")
    ApplicationRunner legacyCacheStartup(ObjectProvider<CacheService> service) {
        return arguments -> service.getObject();
    }
}
