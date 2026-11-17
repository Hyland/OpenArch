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

import static com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration.TASK_SERVICE_PHASE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.same;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;
import java.util.List;
import java.util.Date;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.quartz.CronTrigger;
import org.quartz.JobBuilder;
import org.quartz.Job;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.quartz.JobKey;
import org.quartz.ObjectAlreadyExistsException;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.SchedulerFactory;
import org.quartz.Trigger;
import org.quartz.TriggerKey;
import org.quartz.TriggerBuilder;
import org.quartz.SimpleScheduleBuilder;
import org.quartz.impl.StdSchedulerFactory;
import org.quartz.listeners.JobListenerSupport;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.quartz.SchedulerFactoryBean;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.scheduler.config.SchedulerAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.cluster.BasicClusterService;
import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import io.dropwizard.metrics5.MetricRegistry;

class SchedulerAutoConfigurationTest {

    private ImperativeTransactionFacility transactions;

    @BeforeEach
    void startExistingImperativeTransactionFacility() {
        transactions = ImperativeTransactionFacility.open(300, new MetricRegistry());
    }

    @AfterEach
    void stopTransactionFacility() {
        TransactionHelper.commitOrRollbackTransaction();
        transactions.close();
    }

    @Test
    void ownsQuartzAndRunsSuppliedJobsWithScopedIdentityAndTheExistingTransaction() throws Exception {
        var latch = new CountDownLatch(1);
        var principal = new AtomicReference<String>();
        var transactional = new AtomicBoolean();
        var factories = new AtomicInteger();
        var owned = new AtomicReference<Scheduler>();
        var definition = new ScheduleDefinition("import-job", "0 0 0 1 1 ? 2099", ZoneId.of("Europe/Paris"),
                "scheduled-user", () -> {
                    factories.incrementAndGet();
                    return () -> {
                        transactional.set(TransactionHelper.isTransactionActive());
                        principal.set(LoginContext.getPrincipalStack().getLast().getName());
                        latch.countDown();
                    };
                }, Map.of("parameter", "value"));
        runner().withBean(ScheduleDefinition.class, () -> definition).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(SchedulerService.class);
            var service = context.getBean(QuartzSchedulerService.class);
            var scheduler = context.getBean(Scheduler.class);
            owned.set(scheduler);
            assertThat(service.hasApplicationStarted()).isTrue();
            assertThat(context.getBean(SchedulerFactoryBean.class).isAutoStartup()).isFalse();
            assertThat(scheduler.getMetaData().getThreadPoolSize()).isEqualTo(1);
            var key = new JobKey("import-job", "nuxeo");
            var detail = scheduler.getJobDetail(key);
            assertThat(detail.getJobDataMap().getString("parameter")).isEqualTo("value");
            assertThat(detail.getJobClass()).isEqualTo(ScheduledJobRunner.class);
            var trigger = (CronTrigger) scheduler.getTrigger(new TriggerKey("import-job", "nuxeo"));
            assertThat(trigger.getTimeZone().getID()).isEqualTo("Europe/Paris");
            scheduler.triggerJob(key);
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(transactional).isTrue();
            assertThat(principal).hasValue("scheduled-user");
            assertThat(factories).hasValue(1);
        });
        assertThat(owned.get().isShutdown()).isTrue();
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void failuresConstructingRegisteredJobsRemainVisible(CapturedOutput output) {
        var failure = new IllegalStateException("job factory failed");
        var definition = new ScheduleDefinition("broken", "0 0 0 1 1 ? 2099", () -> {
            throw failure;
        });
        var service = new QuartzSchedulerService(mock(Scheduler.class), new BasicClusterService(false, "test"),
                Duration.ofMinutes(1), List.of(definition));
        var detail = JobBuilder.newJob(ScheduledJobRunner.class).withIdentity("broken", QuartzSchedulerService.JOB_GROUP)
                .usingJobData(ScheduledJobRunner.SCHEDULE_ID, "broken").build();

        assertThatThrownBy(() -> service.createRunner(detail, mock(CoreSessionAccess.class)))
                .isInstanceOf(SchedulerException.class)
                .hasMessage("Cannot construct scheduled job: broken")
                .hasCause(failure);
        assertThat(output).doesNotContain("Skipping Quartz job");
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @ExtendWith(OutputCaptureExtension.class)
    void missingLocalDefinitionsAreSkippedWithoutPuttingTriggersInError(boolean legacyMetadata, CapturedOutput output) {
        runner().run(context -> {
            var scheduler = context.getBean(Scheduler.class);
            var fired = new CountDownLatch(2);
            var failure = new AtomicReference<JobExecutionException>();
            scheduler.getListenerManager().addJobListener(new JobListenerSupport() {
                @Override
                public String getName() {
                    return "missing-schedule-observer";
                }

                @Override
                public void jobWasExecuted(JobExecutionContext execution, JobExecutionException exception) {
                    failure.compareAndSet(null, exception);
                    fired.countDown();
                }
            });
            var data = new JobDataMap();
            data.put(ScheduledJobRunner.SCHEDULE_ID, "not-installed");
            if (legacyMetadata) {
                data.put("class", "unavailable.LegacyScheduledJob");
            }
            var detail = JobBuilder.newJob(ScheduledJobRunner.class)
                    .withIdentity("not-installed", QuartzSchedulerService.JOB_GROUP).usingJobData(data).build();
            var trigger = TriggerBuilder.newTrigger().withIdentity("not-installed", QuartzSchedulerService.JOB_GROUP)
                    .withSchedule(SimpleScheduleBuilder.simpleSchedule().withIntervalInMilliseconds(50).repeatForever())
                    .startNow().build();

            scheduler.scheduleJob(detail, trigger);

            assertThat(fired.await(10, TimeUnit.SECONDS)).isTrue();
            scheduler.pauseTrigger(trigger.getKey());
            assertThat(failure).hasNullValue();
            assertThat(scheduler.getTriggerState(trigger.getKey())).isNotEqualTo(Trigger.TriggerState.ERROR);
            assertThat(scheduler.checkExists(detail.getKey())).isTrue();
        });
        assertThat(output).contains("Skipping Quartz job nuxeo.not-installed: no local schedule definition for not-installed");
    }

    @Test
    void separateContextsCanOwnEqualNamedSchedulersAndRestartOnlyTheirOwnJobs() {
        runner().run(first -> runner().run(second -> {
            assertThat(first).hasNotFailed();
            assertThat(second).hasNotFailed();
            var firstScheduler = first.getBean(Scheduler.class);
            var secondScheduler = second.getBean(Scheduler.class);
            assertThat(firstScheduler).isNotSameAs(secondScheduler);
            assertThat(firstScheduler.getSchedulerName()).isEqualTo(secondScheduler.getSchedulerName());
            var fired = new CountDownLatch(1);
            var foreign = JobBuilder.newJob(ForeignJob.class)
                    .withIdentity("foreign", "external").storeDurably()
                    .usingJobData(new JobDataMap(Map.of("fired", fired))).build();
            firstScheduler.addJob(foreign, false);
            var service = first.getBean(QuartzSchedulerService.class);
            var lifecycle = first.getBean("schedulerServiceLifecycle", SmartLifecycle.class);
            service.stop();
            assertThat(service.hasApplicationStarted()).isFalse();
            assertThat(lifecycle.isRunning()).isFalse();
            assertThat(firstScheduler.isInStandbyMode()).isTrue();
            assertThat(secondScheduler.isInStandbyMode()).isFalse();
            service.start();
            assertThat(service.hasApplicationStarted()).isTrue();
            assertThat(lifecycle.isRunning()).isTrue();
            assertThat(firstScheduler.checkExists(foreign.getKey())).isTrue();
            assertThat(secondScheduler.checkExists(foreign.getKey())).isFalse();
            firstScheduler.triggerJob(foreign.getKey());
            assertThat(fired.await(10, TimeUnit.SECONDS)).isTrue();
        }));
    }

    @Test
    void rejectsDuplicateDefinitionsAndClosesTheInitializedFactoryOnStartupFailure() throws Exception {
        var definition = new ScheduleDefinition("duplicate", "0 0 0 1 1 ? 2099", () -> () -> { });
        var owned = new AtomicReference<Scheduler>();
        runner().withBean("first", ScheduleDefinition.class, () -> definition)
                .withBean("second", ScheduleDefinition.class, () -> definition)
                .withBean(BeanPostProcessor.class, () -> new BeanPostProcessor() {
                    @Override
                    public Object postProcessAfterInitialization(Object bean, String name) {
                        if (bean instanceof SchedulerFactoryBean factory) {
                            owned.set(factory.getScheduler());
                        }
                        return bean;
                    }
                }).run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).rootCause()
                            .isInstanceOf(IllegalArgumentException.class)
                            .hasMessage("Duplicate schedule: duplicate");
                });
        assertThat(owned.get()).isNotNull();
        assertThat(owned.get().isShutdown()).isTrue();
    }

    @Test
    void validatesDefinitionsBeforeQuartzRegistration() {
        assertThatThrownBy(() -> new ScheduleDefinition("invalid", "not a cron", () -> () -> { }))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScheduleDefinition(" ", "0 0 0 1 1 ? 2099", () -> () -> { }))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void startsAfterConsumersAndStopsProducingBeforeTheyStop() throws Exception {
        var consumerRunning = new AtomicBoolean();
        var startupOrdered = new AtomicBoolean();
        var shutdownOrdered = new AtomicBoolean();
        var owned = new AtomicReference<Scheduler>();
        var cluster = mock(ClusterService.class);
        doAnswer(invocation -> {
            startupOrdered.set(consumerRunning.get());
            Runnable work = invocation.getArgument(3);
            work.run();
            return null;
        }).when(cluster).runAtomically(anyString(), any(Duration.class), any(Duration.class), any(Runnable.class));
        SmartLifecycle consumer = new SmartLifecycle() {
            @Override
            public void start() {
                consumerRunning.set(true);
            }

            @Override
            public void stop() {
                try {
                    shutdownOrdered.set(owned.get().isInStandbyMode());
                } catch (SchedulerException e) {
                    throw new AssertionError(e);
                }
                consumerRunning.set(false);
            }

            @Override
            public boolean isRunning() {
                return consumerRunning.get();
            }

            @Override
            public int getPhase() {
                return TASK_SERVICE_PHASE;
            }
        };
        runner(cluster).withBean("consumer", SmartLifecycle.class, () -> consumer)
                .withBean(BeanPostProcessor.class, () -> new BeanPostProcessor() {
                        @Override
                        public Object postProcessAfterInitialization(Object bean, String name) {
                            if (bean instanceof SchedulerFactoryBean factory) {
                                owned.set(factory.getScheduler());
                            }
                            return bean;
                        }
                }).run(context -> assertThat(context).hasNotFailed());
        assertThat(startupOrdered).isTrue();
        assertThat(shutdownOrdered).isTrue();
        assertThat(owned.get().isShutdown()).isTrue();
    }

    @Test
    void explicitSchedulerServiceReplacesTheEntireAssembly() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SchedulerAutoConfiguration.class))
                .withBean(SchedulerService.class, () -> mock(SchedulerService.class)).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(SchedulerService.class);
                    assertThat(context).doesNotHaveBean(SchedulerFactoryBean.class);
                    assertThat(context).doesNotHaveBean(QuartzSchedulerService.class);
                    assertThat(context).doesNotHaveBean("schedulerServiceLifecycle");
                });
    }

    @Test
    void disabledAutoStartupLeavesTheOwnedResourceInStandbyUntilExplicitStart() {
        runner().withPropertyValues("spring.quartz.auto-startup=false").run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(QuartzSchedulerService.class);
            var lifecycle = context.getBean("schedulerServiceLifecycle", SmartLifecycle.class);
            var scheduler = context.getBean(Scheduler.class);
            assertThat(lifecycle.isAutoStartup()).isFalse();
            assertThat(lifecycle.isRunning()).isFalse();
            assertThat(service.hasApplicationStarted()).isFalse();
            assertThat(scheduler.isInStandbyMode()).isTrue();
            lifecycle.start();
            assertThat(lifecycle.isRunning()).isTrue();
            assertThat(service.hasApplicationStarted()).isTrue();
            assertThat(scheduler.isInStandbyMode()).isFalse();
        });
    }

    @Test
    void acceptsAnExplicitFactoryWithoutCreatingAnotherScheduler() {
        var factory = new SchedulerFactoryBean();
        factory.setAutoStartup(false);
        factory.setSchedulerName("CustomScheduleTestQuartz");
        var properties = new Properties();
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        factory.setQuartzProperties(properties);
        runner().withBean(SchedulerFactoryBean.class, () -> factory).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SchedulerFactoryBean.class);
            assertThat(context.getBean(SchedulerFactoryBean.class)).isSameAs(factory);
            assertThat(context.getBean(Scheduler.class).getSchedulerName()).isEqualTo("CustomScheduleTestQuartz");
            assertThat(context.getBean(QuartzSchedulerService.class).hasApplicationStarted()).isTrue();
        });
    }

    @Test
    void usesAnApplicationProvidedSchedulerFactory() throws Exception {
        var properties = new Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", "ProvidedFactoryQuartz");
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        var schedulerFactory = new StdSchedulerFactory();
        schedulerFactory.initialize(properties);
        runner().withBean(SchedulerFactory.class, () -> schedulerFactory).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(Scheduler.class).getSchedulerName()).isEqualTo("ProvidedFactoryQuartz");
        });
    }

    @Test
    void duplicatePersistedScheduleIsDeletedAndRegisteredAgainBeforeStartup() throws Exception {
        var scheduler = mock(Scheduler.class);
        doThrow(new ObjectAlreadyExistsException("trigger already exists")).doReturn(new Date())
                .when(scheduler).scheduleJob(any(JobDetail.class), any(Trigger.class));
        var definition = new ScheduleDefinition("duplicate", "0 0 0 1 1 ? 2099", () -> () -> { });
        var service = new QuartzSchedulerService(scheduler, new BasicClusterService(false, "test"),
                Duration.ofMinutes(1), List.of(definition));

        service.start();

        assertThat(service.isStarted()).isTrue();
        var ordered = inOrder(scheduler);
        var job = ArgumentCaptor.forClass(JobDetail.class);
        var trigger = ArgumentCaptor.forClass(Trigger.class);
        ordered.verify(scheduler).scheduleJob(job.capture(), trigger.capture());
        ordered.verify(scheduler).deleteJob(new JobKey("duplicate", QuartzSchedulerService.JOB_GROUP));
        ordered.verify(scheduler).unscheduleJob(new TriggerKey("duplicate", QuartzSchedulerService.JOB_GROUP));
        ordered.verify(scheduler).scheduleJob(same(job.getValue()), same(trigger.getValue()));
        ordered.verify(scheduler).start();
        verify(scheduler, never()).standby();
        service.stop();
    }

    @Test
    void failureRetryingADuplicateScheduleStillFailsStartup() throws Exception {
        var scheduler = mock(Scheduler.class);
        var failure = new SchedulerException("job store unavailable");
        doThrow(new ObjectAlreadyExistsException("trigger already exists"), failure)
                .when(scheduler).scheduleJob(any(JobDetail.class), any(Trigger.class));
        var definition = new ScheduleDefinition("duplicate", "0 0 0 1 1 ? 2099", () -> () -> { });
        var service = new QuartzSchedulerService(scheduler, new BasicClusterService(false, "test"),
                Duration.ofMinutes(1), List.of(definition));

        assertThatThrownBy(service::start).isInstanceOf(RepositoryException.class).hasCause(failure);
        assertThat(service.isStarted()).isFalse();
        verify(scheduler, never()).start();
        verify(scheduler).standby();
    }

    @Test
    void startupFailureRetainsItsCauseAndAnyStandbyFailure() throws Exception {
        var cluster = mock(ClusterService.class);
        var scheduler = mock(Scheduler.class);
        var failure = new IllegalStateException("cluster startup failed");
        var cleanupFailure = new IllegalStateException("standby failed");
        doThrow(failure).when(cluster)
                .runAtomically(anyString(), any(Duration.class), any(Duration.class), any(Runnable.class));
        doThrow(cleanupFailure).when(scheduler).standby();
        var service = new QuartzSchedulerService(scheduler, cluster, Duration.ofMinutes(1), List.of());
        assertThatThrownBy(service::start).isSameAs(failure)
                .satisfies(error -> assertThat(error.getSuppressed()).containsExactly(cleanupFailure));
        assertThat(service.hasApplicationStarted()).isFalse();
    }

    private ApplicationContextRunner runner() {
        var cluster = mock(ClusterService.class);
        doAnswer(invocation -> {
            Runnable work = invocation.getArgument(3);
            work.run();
            return null;
        }).when(cluster).runAtomically(anyString(), any(Duration.class), any(Duration.class), any(Runnable.class));
        return runner(cluster);
    }

    private ApplicationContextRunner runner(ClusterService cluster) {
        var logins = new LoginServiceImpl(name -> () -> name);
        var sessions = new CoreSessionAccess(() -> {
            throw new AssertionError("Unexpected repository lookup");
        }, () -> logins);
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SchedulerAutoConfiguration.class))
                .withBean(ClusterService.class, () -> cluster)
                .withBean(CoreSessionAccess.class, () -> sessions)
                .withPropertyValues("spring.quartz.scheduler-name=ScheduleTestQuartz",
                        "spring.quartz.properties.org.quartz.threadPool.threadCount=1",
                        "spring.quartz.properties.org.quartz.scheduler.skipUpdateCheck=true",
                        "spring.quartz.wait-for-jobs-to-complete-on-shutdown=true");
    }

    public static class ForeignJob implements Job {
        @Override
        public void execute(JobExecutionContext context) {
            ((CountDownLatch) context.getJobDetail().getJobDataMap().get("fired")).countDown();
        }
    }
}
