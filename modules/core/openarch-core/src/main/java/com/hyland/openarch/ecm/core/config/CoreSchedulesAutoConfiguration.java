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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Scope;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.blob.BlobDeleteScheduledJob;
import com.hyland.openarch.ecm.core.blob.BlobGarbageCollectorScheduledJob;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.LegacyBlobGarbageCollectorScheduledJob;
import com.hyland.openarch.ecm.core.blob.LegacyBlobDeleteScheduledJob;
import com.hyland.openarch.ecm.core.scheduler.ScheduleDefinition;
import com.hyland.openarch.ecm.core.security.UpdateACEStatusScheduledJob;
import com.hyland.openarch.ecm.core.security.RetentionExpiredFinderScheduledJob;
import com.hyland.openarch.ecm.core.security.LegacyUpdateACEStatusScheduledJob;

@AutoConfiguration
public class CoreSchedulesAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    @ConditionalOnMissingBean
    public RetentionExpiredFinderScheduledJob retentionExpiredFinderScheduledJob(TaskService tasks,
            RepositoryManager repositories) {
        return new RetentionExpiredFinderScheduledJob(tasks, repositories);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    @ConditionalOnMissingBean
    public UpdateACEStatusScheduledJob updateAceStatusScheduledJob(TaskService tasks, RepositoryManager repositories) {
        return new UpdateACEStatusScheduledJob(tasks, repositories);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    @ConditionalOnMissingBean
    public BlobGarbageCollectorScheduledJob blobGarbageCollectorScheduledJob(TaskService tasks) {
        return new BlobGarbageCollectorScheduledJob(tasks);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    @ConditionalOnMissingBean
    public BlobDeleteScheduledJob blobDeleteScheduledJob(BlobService blobs) {
        return new BlobDeleteScheduledJob(blobs);
    }

    @Bean
    @ConditionalOnMissingBean(name = "aceScheduler")
    @ConditionalOnProperty(name = "hxpr.ace.scheduler.enabled", matchIfMissing = true)
    public ScheduleDefinition aceScheduler(ObjectProvider<UpdateACEStatusScheduledJob> jobs,
            @Value("${hxpr.ace.scheduler.cron:0 0/5 * * * ?}") String cron, Environment environment) {
        return new ScheduleDefinition("aceScheduler", cron,
                "legacy".equals(environment.getProperty("openarch.runtime.mode")) ? LegacyUpdateACEStatusScheduledJob::new
                        : jobs::getObject);
    }

    @Bean
    @ConditionalOnMissingBean(name = "blobGarbageCollectorScheduler")
    @ConditionalOnProperty(name = "hxpr.blob.gc.scheduler.enabled", matchIfMissing = true)
    public ScheduleDefinition blobGarbageCollectorScheduler(ObjectProvider<BlobGarbageCollectorScheduledJob> jobs,
            @Value("${hxpr.blob.gc.scheduler.cron:0 0 2 * * ?}") String cron, Environment environment) {
        return new ScheduleDefinition("blobGarbageCollectorScheduler", cron,
                "legacy".equals(environment.getProperty("openarch.runtime.mode"))
                        ? LegacyBlobGarbageCollectorScheduledJob::new
                        : jobs::getObject);
    }

    @Bean
    @ConditionalOnMissingBean(name = "blobManagerDeleteMarkedBlobsSchedule")
    @ConditionalOnProperty(name = "hxpr.blob.delete.scheduler.enabled", matchIfMissing = true)
    public ScheduleDefinition blobManagerDeleteMarkedBlobsSchedule(ObjectProvider<BlobDeleteScheduledJob> jobs,
            Environment environment) {
        return new ScheduleDefinition("blobManagerDeleteMarkedBlobsSchedule", "0 0/15 * * * ?",
                "legacy".equals(environment.getProperty("openarch.runtime.mode")) ? LegacyBlobDeleteScheduledJob::new
                        : jobs::getObject);
    }
}
