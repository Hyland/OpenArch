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
package com.hyland.openarch.ecm.core.security;

import static com.hyland.openarch.ecm.core.async.tasks.UpdateACEStatusTaskProcessor.UPDATE_ACE_STATUS_TASK_NAME;
import static com.hyland.openarch.runtime.api.login.LoginService.SYSTEM_USERNAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;

class LegacyUpdateACEStatusScheduledJobTest {

    @Test
    void resolvesLegacyServicesAndDelegatesToNativeJob() {
        var tasks = mock(TaskService.class);
        var repositories = mock(RepositoryManager.class);
        when(repositories.getRepositoryNames()).thenReturn(List.of("first", "second"));

        try (var framework = mockStatic(Framework.class)) {
            framework.when(() -> Framework.getService(TaskService.class)).thenReturn(tasks);
            framework.when(() -> Framework.getService(RepositoryManager.class)).thenReturn(repositories);

            new LegacyUpdateACEStatusScheduledJob().run();

            var submitted = ArgumentCaptor.forClass(RepositoryTask.class);
            verify(tasks, times(2)).submitTask(submitted.capture());
            assertThat(submitted.getAllValues()).extracting(RepositoryTask::getTaskName)
                    .containsExactly(UPDATE_ACE_STATUS_TASK_NAME, UPDATE_ACE_STATUS_TASK_NAME);
            assertThat(submitted.getAllValues()).extracting(RepositoryTask::getRepository)
                    .containsExactly("first", "second");
            assertThat(submitted.getAllValues()).extracting(RepositoryTask::getUsername)
                    .containsOnly(SYSTEM_USERNAME);
            framework.verify(() -> Framework.getService(TaskService.class));
            framework.verify(() -> Framework.getService(RepositoryManager.class));
        }
    }
}
