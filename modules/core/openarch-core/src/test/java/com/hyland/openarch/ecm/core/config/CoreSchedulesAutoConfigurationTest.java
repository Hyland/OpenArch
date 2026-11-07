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

import static com.hyland.openarch.ecm.core.async.tasks.UpdateACEStatusTaskProcessor.UPDATE_ACE_STATUS_TASK_NAME;
import static com.hyland.openarch.ecm.core.blob.BlobGarbageCollectorTaskProcessor.BLOB_GC_TASK_NAME;
import static com.hyland.openarch.ecm.core.async.tasks.RetentionExpiredBatchTaskProcessor.BATCH_RETENTION_EXPIRED_TASK_NAME;
import static com.hyland.openarch.runtime.api.login.LoginService.SYSTEM_USERNAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.message.RepositoryTask;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobDeleteScheduledJob;
import com.hyland.openarch.ecm.core.security.UpdateACEStatusScheduledJob;
import com.hyland.openarch.ecm.core.scheduler.ScheduleDefinition;
import com.hyland.openarch.ecm.core.security.RetentionExpiredFinderScheduledJob;

class CoreSchedulesAutoConfigurationTest {

    @Test
    void retentionFinderUsesOwnedServicesWithoutAddingAnAutomaticSchedule() {
        var tasks = mock(TaskService.class);
        var repositories = mock(RepositoryManager.class);
        when(repositories.getRepositoryNames()).thenReturn(List.of("first", "second"));
        runner().withBean(TaskService.class, () -> tasks)
                .withBean(RepositoryManager.class, () -> repositories).run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(ScheduleDefinition.class)).hasSize(3);
                    var job = context.getBean(RetentionExpiredFinderScheduledJob.class);
                    assertThat(job).isNotSameAs(context.getBean(RetentionExpiredFinderScheduledJob.class));
                    Instant before = Instant.now();
                    job.run();
                    Instant after = Instant.now();
                    var submitted = ArgumentCaptor.forClass(ScrollerTask.class);
                    verify(tasks, times(2)).submitTask(submitted.capture());
                    assertThat(submitted.getAllValues()).extracting(ScrollerTask::getRepository)
                            .containsExactly("first", "second");
                    assertThat(submitted.getAllValues()).allSatisfy(task -> {
                        assertThat(task.getBulkTaskName()).isEqualTo(BATCH_RETENTION_EXPIRED_TASK_NAME);
                        assertThat(task.getUsername()).isEqualTo(SYSTEM_USERNAME);
                        assertThat(task.getTimestamp()).isNull();
                        String query = task.getQuery();
                        Instant cutoff = Instant.parse(
                                query.substring(query.indexOf('\'') + 1, query.lastIndexOf('\'')));
                        assertThat(cutoff).isBetween(before, after);
                        assertThat(query).isEqualTo(RetentionExpiredFinderScheduledJob.QUERY.formatted(cutoff));
                    });
                });
    }

    @Test
    void preservesScheduleIdsAndCreatesInjectedJobsForEachFiring() {
        var tasks = mock(TaskService.class);
        var repositories = mock(RepositoryManager.class);
        var blobs = mock(BlobService.class);
        when(repositories.getRepositoryNames()).thenReturn(List.of("first", "second"));
        runner().withBean(TaskService.class, () -> tasks)
                .withBean(RepositoryManager.class, () -> repositories)
                .withBean(BlobService.class, () -> blobs).run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBeansOfType(ScheduleDefinition.class)).hasSize(3);
                        var ace = context.getBean("aceScheduler", ScheduleDefinition.class);
                        var gc = context.getBean("blobGarbageCollectorScheduler", ScheduleDefinition.class);
                        var deletion = context.getBean("blobManagerDeleteMarkedBlobsSchedule", ScheduleDefinition.class);
                        assertThat(ace.id()).isEqualTo("aceScheduler");
                        assertThat(ace.cronExpression()).isEqualTo("0 0/5 * * * ?");
                        assertThat(gc.cronExpression()).isEqualTo("0 0 2 * * ?");
                        assertThat(deletion.cronExpression()).isEqualTo("0 0/15 * * * ?");
                        assertThat(ace.jobs().get()).isNotSameAs(ace.jobs().get());
                        ace.jobs().get().run();
                        gc.jobs().get().run();
                        deletion.jobs().get().run();
                        var submitted = ArgumentCaptor.forClass(RepositoryTask.class);
                        verify(tasks, times(3)).submitTask(submitted.capture());
                        assertThat(submitted.getAllValues()).extracting(RepositoryTask::getTaskName)
                                .containsExactly(UPDATE_ACE_STATUS_TASK_NAME, UPDATE_ACE_STATUS_TASK_NAME,
                                        BLOB_GC_TASK_NAME);
                        assertThat(submitted.getAllValues()).extracting(RepositoryTask::getRepository)
                                .containsExactly("first", "second", null);
                        verify(blobs).deleteBlobsMarkedForDeletion();
                    });
    }

    @Test
    void preservesExistingCronKeysAndSupportsExplicitNativeDisablement() {
        runner().withPropertyValues("hxpr.ace.scheduler.cron=0 0 1 * * ?",
                "hxpr.blob.gc.scheduler.cron=0 0 3 * * ?").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("aceScheduler", ScheduleDefinition.class).cronExpression())
                            .isEqualTo("0 0 1 * * ?");
                    assertThat(context.getBean("blobGarbageCollectorScheduler", ScheduleDefinition.class)
                            .cronExpression()).isEqualTo("0 0 3 * * ?");
                });
        runner().withPropertyValues("hxpr.ace.scheduler.enabled=false", "hxpr.blob.gc.scheduler.enabled=false",
                "hxpr.blob.delete.scheduler.enabled=false").run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(ScheduleDefinition.class);
                });
    }

    @Test
    void explicitScheduleBeanReplacesTheDefaultContribution() {
        var replacement = new ScheduleDefinition("aceScheduler", "0 0 0 1 1 ? 2099", () -> () -> { });
        runner().withBean("aceScheduler", ScheduleDefinition.class, () -> replacement)
                .withPropertyValues("hxpr.ace.scheduler.cron=not-used").run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("aceScheduler", ScheduleDefinition.class)).isSameAs(replacement);
                    assertThat(context.getBeansOfType(ScheduleDefinition.class)).hasSize(3);
                });
    }

    @Test
    void compatibilitySchedulesUseTypedMetadataAndDeferredSuppliedJobFactories() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(CoreSchedulesAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy", "hxpr.ace.scheduler.cron=0 0 1 * * ?")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(ScheduleDefinition.class)).hasSize(3);
                    var ace = context.getBean("aceScheduler", ScheduleDefinition.class);
                    assertThat(ace.id()).isEqualTo("aceScheduler");
                    assertThat(ace.cronExpression()).isEqualTo("0 0 1 * * ?");
                    assertThat(ace.jobs().get())
                            .isInstanceOf(UpdateACEStatusScheduledJob.class);
                    assertThat(ace.jobs().get()).isNotSameAs(ace.jobs().get());
                    assertThat(context.getBean("blobGarbageCollectorScheduler", ScheduleDefinition.class).cronExpression())
                            .isEqualTo("0 0 2 * * ?");
                    assertThat(context.getBean("blobManagerDeleteMarkedBlobsSchedule", ScheduleDefinition.class)
                            .jobs().get())
                            .isInstanceOf(BlobDeleteScheduledJob.class);
                });
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .withConfiguration(AutoConfigurations.of(CoreSchedulesAutoConfiguration.class));
    }
}
