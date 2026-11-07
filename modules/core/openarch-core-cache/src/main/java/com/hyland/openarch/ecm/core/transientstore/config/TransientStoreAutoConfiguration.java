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
package com.hyland.openarch.ecm.core.transientstore.config;

import java.util.ArrayList;
import java.util.Map;
import java.util.function.Supplier;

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
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.TransientStorageComponent;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreProvider;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.keyvalueblob.KeyValueBlobTransientStore;
import com.hyland.openarch.ecm.core.transientstore.keyvalueblob.LegacyKeyValueBlobTransientStore;
import com.hyland.openarch.runtime.kv.KeyValueService;

/** Spring transient-store assembly; scheduling and GC task registration remain separate concerns. */
@AutoConfiguration(after = BlobServiceAutoConfiguration.class,
        afterName = "com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration")
@EnableConfigurationProperties(TransientStoreProperties.class)
public class TransientStoreAutoConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    @ConditionalOnMissingBean(TransientStoreService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public TransientStorageComponent transientStoreService(ObjectProvider<TransientStoreConfiguration> configurations,
            TransientStoreProperties properties, KeyValueService keyValueService, BlobService blobService) {
        return createService(configurations, properties,
                () -> new KeyValueBlobTransientStore(keyValueService, blobService));
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @Lazy
    @ConditionalOnMissingBean(TransientStoreService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    TransientStorageComponent legacyTransientStoreService(ObjectProvider<TransientStoreConfiguration> configurations,
            TransientStoreProperties properties, KeyValueService keyValueService) {
        return createService(configurations, properties, () -> new LegacyKeyValueBlobTransientStore(keyValueService));
    }

    private TransientStorageComponent createService(ObjectProvider<TransientStoreConfiguration> configurations,
            TransientStoreProperties properties, Supplier<? extends TransientStoreProvider> defaultFactory) {
        var definitions = new ArrayList<>(configurations.stream().toList());
        if (definitions.stream().noneMatch(definition -> "default".equals(definition.name()))) {
            var descriptor = new TransientStoreConfig("default", null, -1, -1, properties.ttl(), properties.ttl2(), Map.of());
            definitions.add(new TransientStoreConfiguration(descriptor, defaultFactory));
        }
        if (definitions.stream().noneMatch(definition -> "authorizationRequestStore".equals(definition.name()))) {
            definitions.add(new TransientStoreConfiguration(new TransientStoreConfig("authorizationRequestStore",
                    null, null, null, 10, 0, Map.of())));
        }
        return new TransientStorageComponent(definitions);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<TransientStoreService> legacyTransientStoreBinding(
            ObjectProvider<TransientStoreService> service) {
        return new LegacyServiceBinding<>(TransientStoreService.class, service::getObject);
    }

    @Bean
    @Order(-400)
    @ConditionalOnBean(name = "legacyTransientStoreService")
    ApplicationRunner legacyTransientStoreStartup(ObjectProvider<TransientStoreService> service) {
        return arguments -> service.getObject();
    }
}
