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
package com.hyland.openarch.runtime.springboot.config;

import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.springboot.framework.LegacyKeyValueService;
import com.hyland.openarch.runtime.springboot.framework.SpringRuntimeServiceProvider;

@Configuration(proxyBeanMethods = false)
public class LegacyRuntimeServicesConfiguration {

    @Bean
    @ConditionalOnMissingBean(KeyValueService.class)
    public KeyValueService legacyKeyValueService(ObjectProvider<KeyValueStoreConfiguration> configurations) {
        if (configurations.stream().findAny().isPresent()) {
            throw new IllegalStateException(
                    "Spring key/value store definitions require a runtime-free application; hybrid applications "
                            + "still compose store configuration through XML");
        }
        return new LegacyKeyValueService();
    }

    @Bean
    public SpringRuntimeServiceProvider springRuntimeServiceProvider(KeyValueService keyValueService,
            ObjectProvider<LegacyServiceBinding<?>> bindings) {
        return new SpringRuntimeServiceProvider(Map.of(KeyValueService.class, keyValueService),
                bindings.orderedStream().toList());
    }
}
