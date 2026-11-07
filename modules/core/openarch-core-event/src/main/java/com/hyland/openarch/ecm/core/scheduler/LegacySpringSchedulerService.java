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

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

import org.quartz.SchedulerFactory;
import org.quartz.spi.TriggerFiredBundle;
import org.springframework.scheduling.quartz.SchedulerFactoryBean;
import org.springframework.scheduling.quartz.SpringBeanJobFactory;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.runtime.cluster.ClusterService;

/** Defers compatibility Quartz initialization until runtime bootstrap has completed. */
public final class LegacySpringSchedulerService implements SchedulerService, AutoCloseable {

    private final SchedulerFactoryBean factory;

    private final QuartzSchedulerService service;

    private boolean closed;

    public LegacySpringSchedulerService(Properties properties, SchedulerFactory schedulerFactory,
            ClusterService cluster, Duration startDuration,
            List<ScheduleDefinition> definitions, CoreSessionAccess sessions, boolean autoStartup,
            boolean waitForJobsToComplete) throws Exception {
        Objects.requireNonNull(sessions);
        factory = new SchedulerFactoryBean();
        if (schedulerFactory == null) {
            if ("com.novemberain.quartz.mongodb.MongoDBJobStore"
                    .equals(properties.getProperty("org.quartz.jobStore.class"))) {
                throw new IllegalStateException("MongoDB Quartz storage requires an explicitly supplied scheduler factory");
            }
            factory.setQuartzProperties(properties);
        } else {
            factory.setSchedulerFactory(schedulerFactory);
        }
        factory.setAutoStartup(false);
        factory.setWaitForJobsToCompleteOnShutdown(waitForJobsToComplete);
        factory.setJobFactory(new SpringBeanJobFactory() {
            @Override
            protected Object createJobInstance(TriggerFiredBundle bundle) throws Exception {
                var detail = bundle.getJobDetail();
                if (detail.getJobClass() == ScheduledJobRunner.class
                        && QuartzSchedulerService.JOB_GROUP.equals(detail.getKey().getGroup())) {
                    return service.createRunner(detail, sessions);
                }
                return super.createJobInstance(bundle);
            }
        });
        try {
            factory.afterPropertiesSet();
            service = new QuartzSchedulerService(factory.getScheduler(), cluster, startDuration, definitions, autoStartup);
        } catch (Exception | Error failure) {
            try {
                factory.destroy();
            } catch (Exception | Error cleanupFailure) {
                if (cleanupFailure != failure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
    }

    public void start() {
        if (closed) {
            throw new IllegalStateException("Scheduler is closed");
        }
        if (service.isAutoStartup()) {
            try {
                service.start();
            } catch (RuntimeException | Error failure) {
                try {
                    close();
                } catch (Exception | Error cleanupFailure) {
                    if (cleanupFailure != failure) {
                        failure.addSuppressed(cleanupFailure);
                    }
                }
                throw failure;
            }
        }
    }

    public void stop() {
        service.stop();
    }

    @Override
    public boolean hasApplicationStarted() {
        return service.hasApplicationStarted();
    }

    @Override
    public void close() throws Exception {
        if (closed) {
            return;
        }
        closed = true;
        try {
            service.stop();
        } finally {
            factory.destroy();
        }
    }
}
