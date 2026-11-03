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

import static com.hyland.openarch.async.tasks.TaskStatus.State.COMPLETED;
import static org.assertj.core.api.Assertions.assertThat;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_DESCRIPTION;

import java.util.ArrayList;
import java.util.List;

import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ContextConfiguration;

import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;

@ContextConfiguration(classes = NativeAsyncTasksServiceTest.DummyTasks.class)
public abstract class NativeAsyncTasksServiceTest extends NativeRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class DummyTasks {
        @Bean
        TaskProcessorConfiguration<BatchTask> dummyTask(TaskProcessorServices services) {
            return new TaskProcessorConfiguration<>(new DummyBatchTaskProcessor(services));
        }
    }

    @Inject
    protected TaskService asyncTasksService;

    protected final List<String> docIds = new ArrayList<>();

    @BeforeEach
    void populateTaskDocuments() {
        var folder = session.createDocumentModel("/", "FolderTest", "SysFolder");
        folder.create();
        for (String name : List.of("Document1", "Document2")) {
            var doc = session.createDocumentModel(folder.getPathAsString(), name, "SysFile");
            doc.create();
            docIds.add(doc.getId());
        }
        session.save();
        nextTransaction();
    }

    protected void waitForAsyncCompletion() {
        nextTransaction();
    }

    @Test
    public void serviceCanTriggerAsyncTask() {
        var task = new ScrollerTask.Builder(DummyBatchTaskProcessor.DUMMY_TASK_NAME, "SELECT * FROM SysFile",
                session.getRepositoryName(), session.getPrincipal().getId()).build();
        String id = asyncTasksService.submitTask(task);
        waitForAsyncCompletion();
        docIds.forEach(doc -> assertThat(session.getDocument(new IdRef(doc)).getPropertyValue(SYS_DESCRIPTION))
                .isEqualTo("Updated description by dummy taskName"));
        assertThat(asyncTasksService.getStatus(id).getState()).isEqualTo(COMPLETED);
    }
}
