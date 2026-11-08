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
package com.hyland.openarch.ecm.core.cache;

import java.util.Map;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.cache.config.CacheServiceAutoConfiguration;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import({ ClusterNodeAutoConfiguration.class, MetricsRegistryAutoConfiguration.class, PubSubAutoConfiguration.class,
        CacheServiceAutoConfiguration.class })
public class CacheTestConfiguration {

    public static final String DEFAULT_TEST_CACHE_NAME = "default-test-cache";

    public static final String MAXSIZE_TEST_CACHE_NAME = "maxsize-test-cache";

    public static final String KEY = "key1";

    public static final String VAL = "val1";

    @Bean
    CacheConfiguration testCacheDefinition() {
        return new CacheConfiguration(DEFAULT_TEST_CACHE_NAME, 1, Map.of(CacheBackendConfiguration.OPTION_MAX_SIZE, "3"));
    }

    @Bean
    CacheConfiguration zeroSizeCacheDefinition() {
        return new CacheConfiguration(MAXSIZE_TEST_CACHE_NAME, 1, Map.of(CacheBackendConfiguration.OPTION_MAX_SIZE, "0"));
    }

    @Bean(DEFAULT_TEST_CACHE_NAME)
    Cache testCache(CacheService service) {
        return service.getCache(DEFAULT_TEST_CACHE_NAME);
    }

    @Bean(MAXSIZE_TEST_CACHE_NAME)
    Cache zeroSizeCache(CacheService service) {
        return service.getCache(MAXSIZE_TEST_CACHE_NAME);
    }
}
