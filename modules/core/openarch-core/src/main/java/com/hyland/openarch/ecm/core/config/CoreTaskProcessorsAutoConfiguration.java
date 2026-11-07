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
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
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
import com.hyland.openarch.async.tasks.executors.BatchTaskExecution;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;

@AutoConfiguration
public class CoreTaskProcessorsAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "deletionTask")
    public TaskProcessorConfiguration<BatchTask> deletionTask(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new DeleteBatchTaskProcessor(services));
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "cleanupOrphansTask")
    public TaskProcessorConfiguration<CleanupOrphansTask> cleanupOrphansTask(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new CleanupOrphansTaskProcessor(services));
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "updateAceStatusTask")
    public TaskProcessorConfiguration<RepositoryTask> updateAceStatusTask(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new UpdateACEStatusTaskProcessor(services));
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "blobGarbageCollectorTask")
    public TaskProcessorConfiguration<RepositoryTask> blobGarbageCollectorTask(TaskProcessorServices services,
            DocumentBlobService blobs) {
        return new TaskProcessorConfiguration<>(new BlobGarbageCollectorTaskProcessor(services, blobs));
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "retentionExpiredTask")
    public TaskProcessorConfiguration<BatchTask> retentionExpiredTask(TaskProcessorServices services, EventService events) {
        return new TaskProcessorConfiguration<>(new RetentionExpiredBatchTaskProcessor(services, events));
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "computeDigestTask")
    public TaskProcessorConfiguration<ComputeDigestTask> computeDigestTask(TaskProcessorServices services,
            BlobService blobs, RepositoryManager repositories, CoreSessionAccess sessions,
            @Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path temporaryDirectory) {
        return new TaskProcessorConfiguration<>(new ComputeDigestTaskProcessor(services,
                (provider, key) -> new ComputeDigestHelper(provider, key, blobs, repositories, sessions,
                        temporaryDirectory)));
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    static class CompatibilityCoreTaskConfiguration {

        @Bean("deletionTask")
        @ConditionalOnMissingBean(name = "deletionTask")
        TaskProcessorConfiguration<BatchTask> deletionTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<CoreSessionAccess> sessions) {
            return new TaskProcessorConfiguration<>(new DeleteBatchTaskProcessor(
                    BatchTaskExecution.from(tasks::getObject, sessions::getObject)));
        }

        @Bean("cleanupOrphansTask")
        @ConditionalOnMissingBean(name = "cleanupOrphansTask")
        TaskProcessorConfiguration<CleanupOrphansTask> cleanupOrphansTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<CoreSessionAccess> sessions) {
            return new TaskProcessorConfiguration<>(new CleanupOrphansTaskProcessor(
                    () -> new TaskProcessorServices(tasks::getObject, sessions.getObject())));
        }

        @Bean("updateAceStatusTask")
        @ConditionalOnMissingBean(name = "updateAceStatusTask")
        TaskProcessorConfiguration<RepositoryTask> updateAceStatusTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<CoreSessionAccess> sessions) {
            return new TaskProcessorConfiguration<>(new UpdateACEStatusTaskProcessor(
                    () -> new TaskProcessorServices(tasks::getObject, sessions.getObject())));
        }

        @Bean("blobGarbageCollectorTask")
        @ConditionalOnMissingBean(name = "blobGarbageCollectorTask")
        TaskProcessorConfiguration<RepositoryTask> blobGarbageCollectorTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<DocumentBlobService> blobs) {
            return new TaskProcessorConfiguration<>(new BlobGarbageCollectorTaskProcessor(tasks::getObject,
                    blobs::getObject));
        }

        @Bean("retentionExpiredTask")
        @ConditionalOnMissingBean(name = "retentionExpiredTask")
        TaskProcessorConfiguration<BatchTask> retentionExpiredTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<CoreSessionAccess> sessions, ObjectProvider<EventService> events) {
            return new TaskProcessorConfiguration<>(new RetentionExpiredBatchTaskProcessor(
                    BatchTaskExecution.from(tasks::getObject, sessions::getObject), events::getObject));
        }

        @Bean("computeDigestTask")
        @ConditionalOnMissingBean(name = "computeDigestTask")
        TaskProcessorConfiguration<ComputeDigestTask> computeDigestTask(ObjectProvider<TaskService> tasks,
                ObjectProvider<BlobService> blobs, ObjectProvider<RepositoryManager> repositories,
                ObjectProvider<CoreSessionAccess> sessions,
                @Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path temporaryDirectory) {
            return new TaskProcessorConfiguration<>(new ComputeDigestTaskProcessor(tasks::getObject,
                    (provider, key) -> new ComputeDigestHelper(provider, key, blobs.getObject(),
                            repositories.getObject(), sessions.getObject(), temporaryDirectory)));
        }
    }
}
