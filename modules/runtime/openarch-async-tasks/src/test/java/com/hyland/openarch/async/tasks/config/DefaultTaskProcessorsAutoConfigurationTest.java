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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.executors.SetPropertiesBatchTaskProcessor;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.impl.DocumentModelListImpl;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class DefaultTaskProcessorsAutoConfigurationTest {

    @Test
    void compatibilityDefaultsAreTypedAndDoNotRequireNativeServices() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DefaultTaskProcessorsAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(TaskProcessorServices.class);
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .extracting(TaskProcessorConfiguration::name)
                            .containsExactlyInAnyOrder("scroller", "setProperties", "setSystemProperties", "updateReadAcls");
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .allSatisfy(definition -> {
                                assertThat(definition.bucketSize()).isEqualTo(100);
                                assertThat(definition.batchSize()).isEqualTo(25);
                                assertThat(definition.processor().getClass().getSimpleName()).doesNotStartWith("Legacy");
                            });
                });
    }

    @Test
    void compatibilityDefaultBatchUsesSuppliedPartitionScopesAndStatusOwner() throws Exception {
        var tasks = mock(TaskService.class);
        var sessions = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        var logins = new LoginServiceImpl(name -> () -> name);
        var task = new BatchTask.Builder("setProperties", "repo", "user", 1)
                .withDocumentIds(java.util.List.of("first", "second")).build();
        var status = new TaskStatus(task.getTaskId());
        when(tasks.getStatus(task.getTaskId())).thenReturn(status);
        when(sessions.getSession("repo")).thenReturn(session);
        when(sessions.loginUserOrSystem("user")).thenAnswer(invocation -> logins.loginUserOrSystem("user"));
        when(session.query(any(String.class))).thenAnswer(invocation -> {
            assertThat(LoginContext.getCurrentPrincipal().getName()).isEqualTo("user");
            return new DocumentModelListImpl();
        });
        try (var framework = mockStatic(Framework.class); var transactions = mockStatic(TransactionHelper.class)) {
            transactions.when(() -> TransactionHelper.runInTransaction(anyInt(), any(Runnable.class)))
                    .thenAnswer(invocation -> {
                        invocation.<Runnable>getArgument(1).run();
                        return null;
                    });
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(DefaultTaskProcessorsAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=legacy")
                    .withBean(TaskService.class, () -> tasks).withBean(CoreSessionAccess.class, () -> sessions)
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        var definition = context.getBean("setPropertiesTask", TaskProcessorConfiguration.class);
                        ((SetPropertiesBatchTaskProcessor) definition.processor()).process(task);
                    });
            framework.verifyNoInteractions();
        }
        verify(sessions, times(2)).getSession("repo");
        verify(sessions, times(2)).loginUserOrSystem("user");
        verify(tasks).setStatus(status);
        assertThat(status.getState()).isEqualTo(TaskStatus.State.COMPLETED);
        assertThat(status.getProcessed()).isEqualTo(2);
        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }
}
