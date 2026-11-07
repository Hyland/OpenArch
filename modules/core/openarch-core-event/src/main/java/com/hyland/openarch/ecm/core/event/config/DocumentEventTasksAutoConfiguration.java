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
package com.hyland.openarch.ecm.core.event.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.async.TrashBatchTaskProcessor;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.executors.BatchTaskExecution;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;

@AutoConfiguration
public class DocumentEventTasksAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "trashTask")
    public TaskProcessorConfiguration<BatchTask> trashTask(ObjectProvider<TaskProcessorServices> services,
            ObjectProvider<TrashService> trash, ObjectProvider<EventService> events, ObjectProvider<TaskService> tasks,
            ObjectProvider<CoreSessionAccess> sessions, Environment environment) {
        return new TaskProcessorConfiguration<>("legacy".equals(environment.getProperty("openarch.runtime.mode"))
                ? new TrashBatchTaskProcessor(BatchTaskExecution.from(tasks::getObject, sessions::getObject),
                        trash::getObject, events::getObject)
                : new TrashBatchTaskProcessor(services.getObject(), trash::getObject, events.getObject()));
    }
}
