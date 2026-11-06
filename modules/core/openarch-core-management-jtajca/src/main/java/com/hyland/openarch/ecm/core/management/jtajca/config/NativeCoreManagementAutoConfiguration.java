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
package com.hyland.openarch.ecm.core.management.jtajca.config;

import jakarta.transaction.TransactionManager;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.jmx.JmxAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jmx.export.MBeanExporter;

import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.management.jtajca.CoreSessionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.TransactionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.internal.DefaultCoreSessionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.internal.DefaultTransactionMonitor;
import com.hyland.openarch.ecm.core.management.jtajca.internal.RepositoryPoolMonitoring;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import io.dropwizard.metrics5.MetricRegistry;

@AutoConfiguration(after = JmxAutoConfiguration.class)
@ConditionalOnProperty(name = "spring.jmx.enabled", havingValue = "true")
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
@ImportAutoConfiguration(JmxAutoConfiguration.class)
public class NativeCoreManagementAutoConfiguration {

    @Bean(initMethod = "install", destroyMethod = "uninstall")
    @ConditionalOnMissingBean(CoreSessionMonitor.class)
    DefaultCoreSessionMonitor nativeCoreSessionMonitor(CoreSessionService sessions, MetricRegistry metrics,
            MBeanExporter exporter) {
        exporter.addExcludedBean("nativeCoreSessionMonitor");
        return new DefaultCoreSessionMonitor(sessions, metrics, exporter);
    }

    @Bean(initMethod = "install", destroyMethod = "uninstall")
    @ConditionalOnMissingBean(TransactionMonitor.class)
    DefaultTransactionMonitor nativeTransactionMonitor(TransactionManager manager, MBeanExporter exporter) {
        exporter.addExcludedBean("nativeTransactionMonitor");
        return new DefaultTransactionMonitor(manager, exporter);
    }

    @Bean(initMethod = "start", destroyMethod = "stop")
    @ConditionalOnMissingBean
    RepositoryPoolMonitoring repositoryPoolMonitoring(RepositoryService repositories, MetricRegistry metrics,
            MBeanExporter exporter) {
        return new RepositoryPoolMonitoring(repositories, metrics, exporter);
    }
}
