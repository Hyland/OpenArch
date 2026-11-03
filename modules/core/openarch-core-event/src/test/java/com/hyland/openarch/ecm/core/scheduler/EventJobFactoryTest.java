/*
 * (C) Copyright 2007-2026 Hyland (https://www.hyland.com/).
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

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;

import static org.assertj.core.api.Assertions.assertThat;

public class EventJobFactoryTest {
    @Test
    public void test() throws SchedulerException {
        new ApplicationContextRunner().withUserConfiguration(NativeSchedulerTestConfiguration.class)
                .withPropertyValues("test.schedule.id=testScheduler", "test.schedule.cron=0 0 0 1 1 ? 2099",
                        "spring.quartz.properties.org.quartz.threadPool.threadCount=1",
                        "spring.quartz.wait-for-jobs-to-complete-on-shutdown=true")
                .run(context -> {
                    Scheduler scheduler = context.getBean(Scheduler.class);
                    JobDetail jobDetail = scheduler.getJobDetail(new JobKey("testScheduler", "nuxeo"));
                    assertThat(jobDetail).isNotNull();
                    assertThat(jobDetail.getJobClass().isAnnotationPresent(DisallowConcurrentExecution.class)).isTrue();
                });
    }
}
