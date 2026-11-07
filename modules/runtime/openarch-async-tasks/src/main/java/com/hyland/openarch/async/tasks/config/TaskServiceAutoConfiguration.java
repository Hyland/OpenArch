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
package com.hyland.openarch.async.tasks.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskRunner;
import com.hyland.openarch.async.tasks.TaskRunnerFactory;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskServiceImpl;
import com.hyland.openarch.async.tasks.mem.MemTaskRunner;
import com.hyland.openarch.async.tasks.message.Task;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.kv.KeyValueService;

@AutoConfiguration
public class TaskServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(TaskService.class)
    static class DefaultTaskServiceConfiguration {

        @Bean
        @ConditionalOnMissingBean(TaskRunnerFactory.class)
        TaskRunnerFactory memoryTaskRunnerFactory() {
            return new TaskRunnerFactory() {
                @Override
                public <T extends Task> TaskRunner<T> createRunner(TaskService service) {
                    return new MemTaskRunner<>(service);
                }
            };
        }

        @Bean(destroyMethod = "close")
        @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
        TaskServiceImpl taskService(ObjectProvider<TaskProcessorConfiguration<?>> processors,
                TaskRunnerFactory runnerFactory, KeyValueService keyValueService,
                ObjectProvider<RepositoryManager> repositories, ObjectProvider<ClusterService> clusterService) {
            return new TaskServiceImpl(processors.orderedStream().toList(), runnerFactory, keyValueService,
                    repositories::getIfAvailable, clusterService.getIfAvailable());
        }

        @Bean
        @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
        SmartLifecycle taskServiceLifecycle(TaskServiceImpl service) {
            return new SmartLifecycle() {
                @Override
                public int getPhase() {
                    return Integer.MAX_VALUE - 50;
                }

                @Override
                public void start() {
                    service.start();
                }

                @Override
                public void stop() {
                    service.close();
                }

                @Override
                public boolean isRunning() {
                    return service.isRunning();
                }
            };
        }

        @Bean(initMethod = "start", destroyMethod = "close")
        @Lazy
        @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
        TaskServiceImpl legacyTaskService(ObjectProvider<TaskProcessorConfiguration<?>> processors,
                TaskRunnerFactory runnerFactory, KeyValueService keyValues,
                ObjectProvider<RepositoryManager> repositories, ObjectProvider<ClusterService> cluster) {
            return new TaskServiceImpl(processors.orderedStream().toList(), runnerFactory, keyValues,
                    repositories::getIfAvailable, cluster.getIfAvailable());
        }

        @Bean
        @Order(-160)
        @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
        ApplicationRunner initializeCompatibilityTasks(ObjectProvider<TaskService> service) {
            return arguments -> service.getObject();
        }

        @EventListener
        @Order(Ordered.HIGHEST_PRECEDENCE + 100)
        void quiesceCompatibilityTasks(ContextClosedEvent event) {
            if (event.getApplicationContext() instanceof ConfigurableApplicationContext context
                    && context.getBeanFactory().containsSingleton("legacyTaskService")) {
                context.getBean("legacyTaskService", TaskServiceImpl.class).close();
            }
        }
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<TaskService> legacyTaskServiceBinding(ObjectProvider<TaskService> tasks) {
        return new LegacyServiceBinding<>(TaskService.class, tasks::getObject);
    }
}
