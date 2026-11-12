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
package com.hyland.openarch.runtime.mongodb.quartz.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quartz.Scheduler;
import org.quartz.SchedulerFactory;
import org.quartz.core.QuartzScheduler;
import org.quartz.impl.StdScheduler;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.mongodb.client.MongoDatabase;
import com.novemberain.quartz.mongodb.MongoDBJobStore;

class MongoQuartzAutoConfigurationTest {

    @Test
    void schedulerThreadRetainsTheDeployedDaemonAndNameDefaults() {
        try (var jobStores = mockConstruction(MongoDBJobStore.class)) {
            runner().run(context -> {
                assertThat(context).hasNotFailed();
                Scheduler scheduler = context.getBean(SchedulerFactory.class).getScheduler();
                try {
                    Thread thread = schedulerThread(scheduler);
                    assertThat(thread.isAlive()).isTrue();
                    assertThat(thread.isDaemon()).isTrue();
                    assertThat(thread.getName()).isEqualTo("Quartz_Scheduler");
                } finally {
                    scheduler.shutdown(true);
                }
            });
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void explicitSchedulerThreadSettingsOverrideTheDefaults(boolean daemon) {
        String threadName = "custom-quartz-" + UUID.randomUUID();
        try (var jobStores = mockConstruction(MongoDBJobStore.class)) {
            runner().withPropertyValues(
                    "spring.quartz.properties.org.quartz.scheduler.makeSchedulerThreadDaemon=" + daemon,
                    "spring.quartz.properties.org.quartz.scheduler.threadName=" + threadName)
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        Scheduler scheduler = context.getBean(SchedulerFactory.class).getScheduler();
                        try {
                            Thread thread = schedulerThread(scheduler);
                            assertThat(thread.isAlive()).isTrue();
                            assertThat(thread.isDaemon()).isEqualTo(daemon);
                            assertThat(thread.getName()).isEqualTo(threadName);
                        } finally {
                            scheduler.shutdown(true);
                        }
                    });
        }
    }

    private static ApplicationContextRunner runner() {
        var mongo = mock(MongoDBConnectionService.class);
        when(mongo.getDatabase()).thenReturn(mock(MongoDatabase.class));
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(MongoQuartzAutoConfiguration.class))
                .withBean(MongoDBConnectionService.class, () -> mongo)
                .withPropertyValues("spring.quartz.scheduler-name=mongo-quartz-" + UUID.randomUUID(),
                        "spring.quartz.properties.org.quartz.threadPool.threadCount=1");
    }

    private static Thread schedulerThread(Scheduler scheduler) throws ReflectiveOperationException {
        var schedulerField = StdScheduler.class.getDeclaredField("sched");
        schedulerField.setAccessible(true);
        var threadField = QuartzScheduler.class.getDeclaredField("schedThread");
        threadField.setAccessible(true);
        return (Thread) threadField.get(schedulerField.get(scheduler));
    }
}
