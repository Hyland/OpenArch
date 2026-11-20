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

import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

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

    public static final int TASK_SERVICE_PHASE = 200;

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

        @Bean
        TaskServiceImpl taskService(List<TaskProcessorConfiguration<?>> processors,
                TaskRunnerFactory runnerFactory, KeyValueService keyValueService,
                ObjectProvider<RepositoryManager> repositories, ObjectProvider<ClusterService> clusterService,
                Environment environment) {
            return new TaskServiceImpl(processors, runnerFactory, keyValueService,
                    repositories::getIfAvailable, clusterService.getIfAvailable(), environment::getProperty);
        }

        @Bean
        SmartLifecycle taskServiceLifecycle(TaskServiceImpl service) {
            // Register runners with the bean, but consume only after singleton initialization and Transform startup.
            return new SmartLifecycle() {
                @Override
                public int getPhase() {
                    // Stop after the web server has drained, so in-flight requests can still submit tasks,
                    // and before Transform and the event service, which running tasks use.
                    return TASK_SERVICE_PHASE;
                }

                @Override
                public void start() {
                    service.start();
                }

                @Override
                public void stop() {
                    service.stop();
                }

                @Override
                public boolean isRunning() {
                    return service.isStarted();
                }
            };
        }

    }

}
