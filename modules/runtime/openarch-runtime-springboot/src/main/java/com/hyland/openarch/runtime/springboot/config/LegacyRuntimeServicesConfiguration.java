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
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.springboot.framework.SpringRuntimeServiceProvider;

@Configuration(proxyBeanMethods = false)
public class LegacyRuntimeServicesConfiguration {

    @Bean
    public SpringRuntimeServiceProvider springRuntimeServiceProvider(ObjectProvider<LegacyServiceBinding<?>> bindings) {
        return new SpringRuntimeServiceProvider(Map.of(), bindings.orderedStream().toList());
    }
}
