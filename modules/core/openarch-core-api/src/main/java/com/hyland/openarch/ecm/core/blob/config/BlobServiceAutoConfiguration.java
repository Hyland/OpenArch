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
package com.hyland.openarch.ecm.core.blob.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobServiceImpl;
import com.hyland.openarch.ecm.core.blob.LegacyBlobProviderRuntimeServices;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

/** Spring blob-service ownership; compatibility mode defers its remaining XML provider catalog. */
@AutoConfiguration(after = KeyValueAutoConfiguration.class)
@EnableConfigurationProperties(BlobDeletionProperties.class)
public class BlobServiceAutoConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    @ConditionalOnMissingBean(BlobService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public BlobServiceImpl blobService(ObjectProvider<BlobProviderConfiguration> configurations,
            KeyValueService keyValueService, BlobDeletionProperties properties) {
        return new BlobServiceImpl(configurations.stream().toList(), keyValueService, properties.getDelay());
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @Lazy
    @ConditionalOnMissingBean(BlobService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    BlobServiceImpl legacyBlobService(KeyValueService keyValueService, BlobDeletionProperties properties) {
        return new BlobServiceImpl(LegacyBlobProviderRuntimeServices::configurations, keyValueService, properties.getDelay());
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<BlobService> legacyBlobServiceBinding(ObjectProvider<BlobService> service) {
        return new LegacyServiceBinding<>(BlobService.class, service::getObject);
    }

    @Bean
    @Order(-175)
    @ConditionalOnBean(name = "legacyBlobService")
    ApplicationRunner legacyBlobStartup(ObjectProvider<BlobService> service) {
        return arguments -> service.getObject();
    }
}
