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

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import java.nio.file.Path;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.ecm.core.async.tasks.DeleteBatchTaskProcessor;
import com.hyland.openarch.ecm.core.async.tasks.CleanupOrphansTask;
import com.hyland.openarch.ecm.core.async.tasks.CleanupOrphansTaskProcessor;
import com.hyland.openarch.ecm.core.async.tasks.UpdateACEStatusTaskProcessor;
import com.hyland.openarch.ecm.core.async.tasks.RetentionExpiredBatchTaskProcessor;
import com.hyland.openarch.ecm.core.blob.BlobGarbageCollectorTaskProcessor;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.async.tasks.ComputeDigestTask;
import com.hyland.openarch.ecm.core.async.tasks.ComputeDigestTaskProcessor;
import com.hyland.openarch.ecm.core.blob.ComputeDigestHelper;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;

@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
public class CoreTaskProcessorsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "deletionTask")
    public TaskProcessorConfiguration<BatchTask> deletionTask(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new DeleteBatchTaskProcessor(services));
    }

    @Bean
    @ConditionalOnMissingBean(name = "cleanupOrphansTask")
    public TaskProcessorConfiguration<CleanupOrphansTask> cleanupOrphansTask(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new CleanupOrphansTaskProcessor(services));
    }

    @Bean
    @ConditionalOnMissingBean(name = "updateAceStatusTask")
    public TaskProcessorConfiguration<RepositoryTask> updateAceStatusTask(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new UpdateACEStatusTaskProcessor(services));
    }

    @Bean
    @ConditionalOnMissingBean(name = "blobGarbageCollectorTask")
    public TaskProcessorConfiguration<RepositoryTask> blobGarbageCollectorTask(TaskProcessorServices services,
            DocumentBlobService blobs) {
        return new TaskProcessorConfiguration<>(new BlobGarbageCollectorTaskProcessor(services, blobs));
    }

    @Bean
    @ConditionalOnMissingBean(name = "retentionExpiredTask")
    public TaskProcessorConfiguration<BatchTask> retentionExpiredTask(TaskProcessorServices services, EventService events) {
        return new TaskProcessorConfiguration<>(new RetentionExpiredBatchTaskProcessor(services, events));
    }

    @Bean
    @ConditionalOnMissingBean(name = "computeDigestTask")
    public TaskProcessorConfiguration<ComputeDigestTask> computeDigestTask(TaskProcessorServices services,
            BlobService blobs, RepositoryManager repositories, CoreSessionAccess sessions,
            @Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path temporaryDirectory) {
        return new TaskProcessorConfiguration<>(new ComputeDigestTaskProcessor(services,
                (provider, key) -> new ComputeDigestHelper(provider, key, blobs, repositories, sessions,
                        temporaryDirectory)));
    }
}
