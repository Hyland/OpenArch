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
package com.hyland.openarch.async.tasks;

import static org.mockito.Mockito.mock;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import(ImperativeTransactionAutoConfiguration.class)
@ImportAutoConfiguration({ KeyValueAutoConfiguration.class, TaskServiceAutoConfiguration.class })
public class NativeTaskTestConfiguration {

    @Bean
    TaskProcessorServices processorServices(ObjectProvider<TaskService> tasks) {
        return new TaskProcessorServices(tasks::getObject, mock(CoreSessionAccess.class));
    }

    @Configuration(proxyBeanMethods = false)
    public static class DummyTasks {
        @Bean
        TaskProcessorConfiguration<BatchTask> dummyTask(TaskProcessorServices services) {
            return new TaskProcessorConfiguration<>(new DummyBatchTaskProcessor(services));
        }
    }
}
