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
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.executors.SetPropertiesBatchTaskProcessor;
import com.hyland.openarch.async.tasks.executors.SetSystemPropertiesBatchTaskProcessor;
import com.hyland.openarch.async.tasks.executors.UpdateReadAclsBatchTaskProcessor;
import com.hyland.openarch.async.tasks.executors.LegacySetPropertiesBatchTaskProcessor;
import com.hyland.openarch.async.tasks.executors.LegacySetSystemPropertiesBatchTaskProcessor;
import com.hyland.openarch.async.tasks.executors.LegacyUpdateReadAclsBatchTaskProcessor;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.async.tasks.scroller.BatchingScrollerTaskProcessor;
import com.hyland.openarch.async.tasks.scroller.LegacyBatchingScrollerTaskProcessor;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;

@AutoConfiguration
public class DefaultTaskProcessorsAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(TaskProcessorServices.class)
    public TaskProcessorServices taskProcessorServices(ObjectProvider<TaskService> tasks, CoreSessionAccess sessions) {
        return new TaskProcessorServices(tasks::getObject, sessions);
    }

    @Bean
    @ConditionalOnMissingBean(name = "scrollerTask")
    public TaskProcessorConfiguration<ScrollerTask> scrollerTask(ObjectProvider<TaskProcessorServices> services,
            Environment environment) {
        return new TaskProcessorConfiguration<>("legacy".equals(environment.getProperty("openarch.runtime.mode"))
                ? new LegacyBatchingScrollerTaskProcessor() : new BatchingScrollerTaskProcessor(services.getObject()));
    }

    @Bean
    @ConditionalOnMissingBean(name = "setPropertiesTask")
    public TaskProcessorConfiguration<BatchTask> setPropertiesTask(ObjectProvider<TaskProcessorServices> services,
            Environment environment) {
        return new TaskProcessorConfiguration<>("legacy".equals(environment.getProperty("openarch.runtime.mode"))
                ? new LegacySetPropertiesBatchTaskProcessor() : new SetPropertiesBatchTaskProcessor(services.getObject()));
    }

    @Bean
    @ConditionalOnMissingBean(name = "setSystemPropertiesTask")
    public TaskProcessorConfiguration<BatchTask> setSystemPropertiesTask(ObjectProvider<TaskProcessorServices> services,
            Environment environment) {
        return new TaskProcessorConfiguration<>("legacy".equals(environment.getProperty("openarch.runtime.mode"))
                ? new LegacySetSystemPropertiesBatchTaskProcessor()
                : new SetSystemPropertiesBatchTaskProcessor(services.getObject()));
    }

    @Bean
    @ConditionalOnMissingBean(name = "updateReadAclsTask")
    public TaskProcessorConfiguration<BatchTask> updateReadAclsTask(ObjectProvider<TaskProcessorServices> services,
            Environment environment) {
        return new TaskProcessorConfiguration<>("legacy".equals(environment.getProperty("openarch.runtime.mode"))
                ? new LegacyUpdateReadAclsBatchTaskProcessor() : new UpdateReadAclsBatchTaskProcessor(services.getObject()));
    }
}
