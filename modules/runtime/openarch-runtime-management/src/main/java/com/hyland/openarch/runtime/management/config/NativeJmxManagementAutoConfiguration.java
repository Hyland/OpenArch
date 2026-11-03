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
package com.hyland.openarch.runtime.management.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jmx.JmxAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.runtime.management.MBeanServerLocator;
import com.hyland.openarch.runtime.management.ServerLocator;

@AutoConfiguration(after = JmxAutoConfiguration.class)
@ConditionalOnProperty(name = "spring.jmx.enabled", havingValue = "true")
@ImportAutoConfiguration(JmxAutoConfiguration.class)
public class NativeJmxManagementAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(ServerLocator.class)
    MBeanServerLocator serverLocator(MBeanExporter exporter) {
        return new MBeanServerLocator(exporter.getServer());
    }
}
