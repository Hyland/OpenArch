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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.scheduler.ScheduleDefinition;
import com.hyland.openarch.ecm.core.transientstore.TransientStorageGCScheduledJob;
import com.hyland.openarch.ecm.core.transientstore.TransientStorageGCTaskProcessor;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;

@AutoConfiguration(after = { TransientStoreAutoConfiguration.class, TaskServiceAutoConfiguration.class })
public class TransientStoreTasksAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnBean({ TaskService.class, TransientStoreService.class })
    @ConditionalOnMissingBean(name = "transientStorageGCTask")
    public TaskProcessorConfiguration<RepositoryTask> transientStorageGCTask(ObjectProvider<TaskService> tasks,
            TransientStoreService stores) {
        return new TaskProcessorConfiguration<>(new TransientStorageGCTaskProcessor(tasks::getObject, stores));
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnBean({ TaskService.class, TransientStoreService.class })
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    @ConditionalOnMissingBean
    public TransientStorageGCScheduledJob transientStorageGCScheduledJob(TaskService tasks) {
        return new TransientStorageGCScheduledJob(tasks);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnBean({ TaskService.class, TransientStoreService.class })
    @ConditionalOnMissingBean(name = "transientStoreGC")
    @ConditionalOnProperty(name = "nuxeo.transientstore.gc.enabled", matchIfMissing = true)
    public ScheduleDefinition transientStoreGC(ObjectProvider<TransientStorageGCScheduledJob> jobs) {
        return new ScheduleDefinition("transientStoreGC", "0 0/20 * * * ?", jobs::getObject);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    static class CompatibilityTransientStoreScheduleConfiguration {

        @Bean
        @ConditionalOnMissingBean(name = "transientStorageGCTask")
        TaskProcessorConfiguration<RepositoryTask> transientStorageGCTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<TransientStoreService> stores) {
            return new TaskProcessorConfiguration<>(new TransientStorageGCTaskProcessor(tasks::getObject,
                    stores::getObject));
        }

        @Bean
        @ConditionalOnMissingBean(name = "transientStoreGC")
        @ConditionalOnProperty(name = "nuxeo.transientstore.gc.enabled", matchIfMissing = true)
        ScheduleDefinition transientStoreGC(ObjectProvider<TaskService> tasks) {
            return new ScheduleDefinition("transientStoreGC", "0 0/20 * * * ?",
                    () -> new TransientStorageGCScheduledJob(tasks::getObject));
        }
    }
}
