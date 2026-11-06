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
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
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
        TaskServiceImpl taskService(ObjectProvider<TaskProcessorConfiguration<?>> processors,
                TaskRunnerFactory runnerFactory, KeyValueService keyValueService,
                ObjectProvider<RepositoryManager> repositories, ObjectProvider<ClusterService> clusterService) {
            return new TaskServiceImpl(processors.orderedStream().toList(), runnerFactory, keyValueService,
                    repositories::getIfAvailable, clusterService.getIfAvailable());
        }

        @Bean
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
    }
}
