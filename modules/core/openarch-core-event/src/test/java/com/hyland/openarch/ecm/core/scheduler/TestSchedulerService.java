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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.format.DateTimeFormatter;

import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.quartz.Scheduler;
import org.quartz.impl.matchers.GroupMatcher;

public class TestSchedulerService {

    public static final DateTimeFormatter CRON_EXPRESSION_FORMATTER = DateTimeFormatter.ofPattern("s m H d M ? yyyy");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulerTestConfiguration.class)
            .withPropertyValues("spring.quartz.properties.org.quartz.threadPool.threadCount=1",
                    "spring.quartz.wait-for-jobs-to-complete-on-shutdown=true");

    @Test
    public void testScheduleRegistration() throws Exception {
        runner.run(context -> {
            var job = context.getBean(DummyScheduledJob.class);
            assertTrue(job.awaitCall());
            assertTrue(job.getCount() >= 1);
        });
    }

    @Test
    public void testConfig() throws Exception {
        runner.run(context -> {
            assertTrue(context.getBean(DummyScheduledJob.class).awaitCall());
            var scheduler = context.getBean(Scheduler.class);
            assertTrue(scheduler.checkExists(new JobKey("testing", QuartzSchedulerService.JOB_GROUP)));
        });
    }

    @Test
    public void testDisableSchedule() throws Exception {
        runner.withPropertyValues("test.schedule.enabled=false").run(context -> {
            assertTrue(context.getBean(Scheduler.class).getJobKeys(
                    GroupMatcher.jobGroupEquals(QuartzSchedulerService.JOB_GROUP)).isEmpty());
            assertEquals(0, context.getBean(DummyScheduledJob.class).getCount());
        });
    }

}
