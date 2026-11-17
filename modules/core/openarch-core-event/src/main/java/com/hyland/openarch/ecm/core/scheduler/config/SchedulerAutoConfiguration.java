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
package com.hyland.openarch.ecm.core.scheduler.config;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.quartz.spi.TriggerFiredBundle;
import org.quartz.SchedulerException;
import org.quartz.SchedulerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.quartz.SchedulerFactoryBean;
import org.springframework.scheduling.quartz.SpringBeanJobFactory;

import com.hyland.openarch.common.utils.DurationUtils;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.scheduler.QuartzSchedulerService;
import com.hyland.openarch.ecm.core.scheduler.ScheduleDefinition;
import com.hyland.openarch.ecm.core.scheduler.ScheduledJobRunner;
import com.hyland.openarch.ecm.core.scheduler.SchedulerService;
import com.hyland.openarch.runtime.cluster.ClusterService;

@AutoConfiguration
@ConditionalOnMissingBean(SchedulerService.class)
public class SchedulerAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(SchedulerFactoryBean.class)
    public SchedulerFactoryBean schedulerFactoryBean(
            @Qualifier("scheduledJobFactory") SpringBeanJobFactory jobs, Environment environment,
            ObjectProvider<SchedulerFactory> schedulerFactories) {
        var factory = new SchedulerFactoryBean();
        var properties = new Properties();
        properties.putAll(Binder.get(environment)
                .bind("spring.quartz.properties", Bindable.mapOf(String.class, String.class)).orElse(Map.of()));
        SchedulerFactory schedulerFactory = schedulerFactories.getIfAvailable();
        if (schedulerFactory == null) {
            factory.setQuartzProperties(properties);
        } else {
            factory.setSchedulerFactory(schedulerFactory);
        }
        String name = environment.getProperty("spring.quartz.scheduler-name");
        if (name != null) {
            factory.setSchedulerName(name);
        }
        factory.setAutoStartup(false);
        factory.setPhase(Integer.MIN_VALUE);
        factory.setWaitForJobsToCompleteOnShutdown(environment.getProperty(
                "spring.quartz.wait-for-jobs-to-complete-on-shutdown", Boolean.class, false));
        factory.setJobFactory(jobs);
        return factory;
    }

    @Bean
    public SpringBeanJobFactory scheduledJobFactory(ObjectProvider<QuartzSchedulerService> services,
            CoreSessionAccess sessions) {
        return new SpringBeanJobFactory() {
            @Override
            protected Object createJobInstance(TriggerFiredBundle bundle) throws Exception {
                var detail = bundle.getJobDetail();
                if (detail.getJobClass() == ScheduledJobRunner.class
                        && QuartzSchedulerService.JOB_GROUP.equals(detail.getKey().getGroup())) {
                    return services.getObject().createRunner(detail, sessions);
                }
                return super.createJobInstance(bundle);
            }
        };
    }

    @Bean
    public QuartzSchedulerService schedulerService(SchedulerFactoryBean factory, ClusterService cluster,
            List<ScheduleDefinition> definitions, Environment environment,
            @Qualifier("scheduledJobFactory") SpringBeanJobFactory jobs) throws SchedulerException {
        if (factory.isAutoStartup()) {
            throw new IllegalArgumentException("Schedule reconciliation requires Quartz factory autoStartup=false");
        }
        var duration = DurationUtils.parsePositive(
                environment.getProperty(SchedulerService.CLUSTER_START_DURATION_PROP),
                SchedulerService.CLUSTER_START_DURATION_DEFAULT);
        jobs.setSchedulerContext(factory.getScheduler().getContext());
        factory.getScheduler().setJobFactory(jobs);
        return new QuartzSchedulerService(factory.getScheduler(), cluster, duration, definitions);
    }

    @Bean
    public SmartLifecycle schedulerServiceLifecycle(QuartzSchedulerService service, Environment environment) {
        boolean autoStartup = environment.getProperty("spring.quartz.auto-startup", Boolean.class, true);
        return new SmartLifecycle() {
            @Override
            public void start() {
                service.start();
            }

            @Override
            public void stop() {
                service.stop();
            }

            @Override
            public boolean isRunning() {
                return service.isStarted();
            }

            @Override
            public boolean isAutoStartup() {
                return autoStartup;
            }

            @Override
            public int getPhase() {
                return DEFAULT_PHASE;
            }
        };
    }
}
