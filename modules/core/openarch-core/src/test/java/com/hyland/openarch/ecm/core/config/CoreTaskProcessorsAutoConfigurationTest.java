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
package com.hyland.openarch.ecm.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.event.EventService;

class CoreTaskProcessorsAutoConfigurationTest {

    @Test
    void coreTasksKeepTheirTypedNamesAndBatchSizesWithSuppliedCollaborators() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CoreTaskProcessorsAutoConfiguration.class))
                .withBean(TaskProcessorServices.class,
                        () -> new TaskProcessorServices(() -> mock(TaskService.class), mock(CoreSessionAccess.class)))
                .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                .withBean(DocumentBlobService.class, () -> mock(DocumentBlobService.class))
                .withBean(BlobService.class, () -> mock(BlobService.class))
                .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class))
                .withBean(EventService.class, () -> mock(EventService.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .extracting(TaskProcessorConfiguration::name).containsExactlyInAnyOrder(
                                    "deletion", "cleanupOrphans", "computeDigest", "updateAceStatus",
                                    "blobGarbageCollector", "retentionExpired");
                    assertThat(context.getBeansOfType(TaskProcessorConfiguration.class).values())
                            .allSatisfy(definition -> {
                                assertThat(definition.bucketSize()).isEqualTo(100);
                                assertThat(definition.batchSize()).isEqualTo(25);
                            });
                });
    }
}
