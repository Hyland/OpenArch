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
package com.hyland.openarch.ecm.core.scheduler;

import com.hyland.openarch.common.utils.ExceptionUtils;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.ObjectAlreadyExistsException;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.TriggerBuilder;
import org.quartz.impl.matchers.GroupMatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.cluster.ClusterService;

/** Typed schedule reconciliation and producer lifecycle; Spring owns the Quartz resource. */
public final class QuartzSchedulerService implements SchedulerService, SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(QuartzSchedulerService.class);

    public static final String JOB_GROUP = "nuxeo";

    private final Scheduler scheduler;

    private final ClusterService cluster;

    private final Duration clusterStartDuration;

    private final Map<String, ScheduleDefinition> definitions;

    private final boolean autoStartup;

    private volatile boolean running;

    public QuartzSchedulerService(Scheduler scheduler, ClusterService cluster, Duration clusterStartDuration,
            List<ScheduleDefinition> definitions, boolean autoStartup) {
        this.scheduler = Objects.requireNonNull(scheduler);
        this.cluster = Objects.requireNonNull(cluster);
        this.clusterStartDuration = Objects.requireNonNull(clusterStartDuration);
        if (clusterStartDuration.isZero() || clusterStartDuration.isNegative()) {
            throw new IllegalArgumentException("Scheduler cluster start duration must be positive");
        }
        this.autoStartup = autoStartup;
        var byId = new LinkedHashMap<String, ScheduleDefinition>();
        for (var definition : definitions) {
            if (byId.putIfAbsent(definition.id(), definition) != null) {
                throw new IllegalArgumentException("Duplicate schedule: " + definition.id());
            }
        }
        this.definitions = Collections.unmodifiableMap(byId);
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        ExceptionUtils.runWithCleanup(() ->
            cluster.runAtomically("start-scheduler", clusterStartDuration, Duration.ofSeconds(1), () -> {
                try {
                    reconcileSchedules();
                    running = true;
                    scheduler.start();
                } catch (SchedulerException e) {
                    throw new RepositoryException("Cannot start scheduler", e);
                }
            }), () -> {
            running = false;
            scheduler.standby();
        });
    }

    private void reconcileSchedules() throws SchedulerException {
        scheduler.deleteJobs(new ArrayList<>(scheduler.getJobKeys(GroupMatcher.jobGroupEquals(JOB_GROUP))));
        scheduler.unscheduleJobs(new ArrayList<>(
                scheduler.getTriggerKeys(GroupMatcher.triggerGroupEquals(JOB_GROUP))));
        for (var definition : definitions.values()) {
            var data = new JobDataMap();
            data.putAll(definition.parameters());
            data.put(ScheduledJobRunner.SCHEDULE_ID, definition.id());
            data.put(ScheduledJobRunner.USER_ID, definition.userId());
            var job = JobBuilder.newJob(ScheduledJobRunner.class)
                    .withIdentity(definition.id(), JOB_GROUP).usingJobData(data).build();
            var cron = CronScheduleBuilder.cronSchedule(definition.cronExpression());
            if (definition.timeZone() != null) {
                cron.inTimeZone(TimeZone.getTimeZone(definition.timeZone()));
            }
            var trigger = TriggerBuilder.newTrigger().withIdentity(definition.id(), JOB_GROUP)
                    .withSchedule(cron).build();
            try {
                scheduler.scheduleJob(job, trigger);
            } catch (ObjectAlreadyExistsException e) {
                // Recover from a registration conflict with one retry; propagate any further failure.
                log.debug("Replacing existing Quartz job/trigger for schedule {}", definition.id());
                scheduler.deleteJob(job.getKey());
                // MongoDB job deletion may leave the persisted trigger behind.
                scheduler.unscheduleJob(trigger.getKey());
                scheduler.scheduleJob(job, trigger);
            }
        }
    }

    public ScheduledJobRunner createRunner(JobDetail detail, CoreSessionAccess sessions) throws SchedulerException {
        String id = detail.getJobDataMap().getString(ScheduledJobRunner.SCHEDULE_ID);
        ScheduleDefinition definition = definitions.get(id);
        if (definition == null) {
            throw new SchedulerException("No schedule definition for " + id);
        }
        try {
            return new ScheduledJobRunner(() -> this,
                    Objects.requireNonNull(definition.jobs().get()), sessions);
        } catch (RuntimeException e) {
            throw new SchedulerException("Cannot construct scheduled job: " + id, e);
        }
    }

    @Override
    public void stop() {
        running = false;
        try {
            if (!scheduler.isShutdown()) {
                scheduler.standby();
            }
        } catch (SchedulerException e) {
            throw new RepositoryException("Cannot put scheduler in standby", e);
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public boolean isAutoStartup() {
        return autoStartup;
    }

    @Override
    public boolean hasApplicationStarted() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
