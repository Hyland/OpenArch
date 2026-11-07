/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.async.tasks.message.BatchTask;

@Configuration(proxyBeanMethods = false)
@Import(TaskTestConfiguration.class)
public class RequiredPropertyTasksTestConfiguration {

    public static final String PRESENT_PROPERTY = "test.async.tasks.required.present";

    @Bean
    @ConditionalOnExpression("T(org.springframework.util.StringUtils).hasText(@environment.getProperty('test.async.tasks.required.present'))")
    TaskProcessorConfiguration<BatchTask> gatedPresentTask(TaskProcessorServices services) {
        return task("gatedPresentTask", services);
    }

    @Bean
    @ConditionalOnExpression("T(org.springframework.util.StringUtils).hasText(@environment.getProperty('test.async.tasks.required.absent'))")
    TaskProcessorConfiguration<BatchTask> gatedAbsentTask(TaskProcessorServices services) {
        return task("gatedAbsentTask", services);
    }

    private TaskProcessorConfiguration<BatchTask> task(String name, TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new DummyBatchTaskProcessor(services) {
            @Override
            public String getName() {
                return name;
            }
        });
    }
}
