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
package com.hyland.openarch.ecm.core.event;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventTasksAutoConfiguration;

class DocumentEventTasksAutoConfigurationTest {

    @Test
    void trashWorkerHasNoImplicitCompatibilityServices() throws Exception {
        assertThat(java.nio.file.Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/event/async/LegacyTrashBatchTaskProcessor.java"))
                .doesNotExist();
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/hyland/openarch/ecm/core/event/async/TrashBatchTaskProcessor.java")))
                .doesNotContain("getLegacyTrashService", "getLegacyEventService", "trash == null", "events == null");
    }

    @Test
    void compatibilityTrashTaskUsesTypedRegistrationWithoutNativeCollaborators() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DocumentEventTasksAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(TaskProcessorConfiguration.class);
                    var definition = context.getBean("trashTask", TaskProcessorConfiguration.class);
                    assertThat(definition.name()).isEqualTo("trash");
                    assertThat(definition.processor().getClass().getSimpleName()).isEqualTo("TrashBatchTaskProcessor");
                });
    }
}
