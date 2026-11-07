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
package com.hyland.openarch.ecm.core.scheduler.config;

import java.util.Properties;

import org.quartz.SchedulerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.common.utils.DurationUtils;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.scheduler.LegacySchedulerRuntimeServices;
import com.hyland.openarch.ecm.core.scheduler.LegacySpringSchedulerService;
import com.hyland.openarch.ecm.core.scheduler.ScheduleDefinition;
import com.hyland.openarch.ecm.core.scheduler.SchedulerService;
import com.hyland.openarch.runtime.cluster.ClusterService;

@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacySchedulerAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(SchedulerService.class)
    static class DefaultCompatibilitySchedulerConfiguration {

        @Bean
        @Lazy
        Properties legacyQuartzProperties(Environment environment) throws Exception {
            return LegacySchedulerRuntimeServices.quartzProperties(environment);
        }

        @Bean(initMethod = "start", destroyMethod = "close")
        @Lazy
        LegacySpringSchedulerService legacySchedulerService(ClusterService cluster, CoreSessionAccess sessions,
                ObjectProvider<ScheduleDefinition> definitions, Environment environment,
                @Qualifier("legacyQuartzProperties") Properties properties,
                ObjectProvider<SchedulerFactory> schedulerFactories) throws Exception {
            var duration = DurationUtils.parsePositive(environment.getProperty(SchedulerService.CLUSTER_START_DURATION_PROP),
                    SchedulerService.CLUSTER_START_DURATION_DEFAULT);
            return new LegacySpringSchedulerService(properties, schedulerFactories.getIfAvailable(),
                    cluster, duration, definitions.orderedStream().toList(), sessions,
                    environment.getProperty("spring.quartz.auto-startup", Boolean.class, true),
                    environment.getProperty("spring.quartz.wait-for-jobs-to-complete-on-shutdown", Boolean.class, false));
        }

        @Bean
        @Order(Integer.MAX_VALUE)
        ApplicationRunner initializeCompatibilityScheduler(ObjectProvider<SchedulerService> scheduler) {
            return arguments -> scheduler.getObject();
        }

        @EventListener
        @Order(Ordered.HIGHEST_PRECEDENCE)
        void stopCompatibilityScheduler(ContextClosedEvent event) {
            if (event.getApplicationContext() instanceof ConfigurableApplicationContext context
                    && context.getBeanFactory().containsSingleton("legacySchedulerService")) {
                context.getBean("legacySchedulerService", LegacySpringSchedulerService.class).stop();
            }
        }
    }

    @Bean
    LegacyServiceBinding<SchedulerService> legacySchedulerBinding(ObjectProvider<SchedulerService> scheduler) {
        return new LegacyServiceBinding<>(SchedulerService.class, scheduler::getObject);
    }
}
