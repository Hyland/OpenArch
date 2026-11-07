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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.Scheduler;
import org.quartz.SchedulerFactory;
import org.quartz.JobKey;
import org.quartz.TriggerKey;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.scheduling.quartz.SchedulerFactoryBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.event.ContextClosedEvent;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.config.CoreSessionAccessAutoConfiguration;
import com.hyland.openarch.ecm.core.scheduler.config.LegacySchedulerAutoConfiguration;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import io.dropwizard.metrics5.MetricRegistry;

class LegacySchedulerOwnershipTest {

    @Test
    void typedSchedulesAreLazyBoundAndClosedWithTheirContext() throws Exception {
        var owned = new AtomicReference<Scheduler>();
        var stoppedBeforeRuntime = new AtomicBoolean();
        var definition = new ScheduleDefinition("compatibility-job", "0 0 0 1 1 ? 2099",
                ZoneId.of("Europe/Paris"), "scheduled-user", () -> () -> { }, Map.of("parameter", "value"));
        try (var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any()))
                    .thenReturn(memoryProperties("CompatibilityQuartz"));
            runner(cluster()).withBean(ScheduleDefinition.class, () -> definition).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBeanFactory().containsSingleton("legacySchedulerService")).isFalse();
                legacy.verifyNoInteractions();
                var binding = context.getBean(LegacyServiceBinding.class);
                var service = (LegacySpringSchedulerService) binding.resolve();
                assertThat(service.hasApplicationStarted()).isTrue();
                assertThat(binding.resolve()).isSameAs(service);
                context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments());
                Scheduler scheduler = ((SchedulerFactoryBean) ReflectionTestUtils.getField(service, "factory"))
                        .getScheduler();
                owned.set(scheduler);
                var trigger = (CronTrigger) scheduler.getTrigger(new TriggerKey("compatibility-job", "nuxeo"));
                assertThat(trigger.getCronExpression()).isEqualTo(definition.cronExpression());
                assertThat(trigger.getTimeZone().getID()).isEqualTo("Europe/Paris");
                var data = scheduler.getJobDetail(trigger.getJobKey()).getJobDataMap();
                assertThat(data).containsEntry("userid", "scheduled-user").containsEntry("parameter", "value");
                assertThat(data).doesNotContainKey("class");
                context.addApplicationListener(event -> {
                    if (event instanceof ContextClosedEvent) {
                        try {
                            stoppedBeforeRuntime.set(scheduler.isInStandbyMode() && !service.hasApplicationStarted());
                        } catch (org.quartz.SchedulerException e) {
                            throw new AssertionError(e);
                        }
                    }
                });
            });
            assertThat(stoppedBeforeRuntime).isTrue();
            assertThat(owned.get().isShutdown()).isTrue();
        }
    }

    @Test
    void compatibilityFactoryRunsTypedJobsWithTheSuppliedLoginAndImperativeTransaction() {
        var fired = new CountDownLatch(1);
        var principal = new AtomicReference<String>();
        var transactional = new AtomicBoolean();
        var definition = new ScheduleDefinition("compatibility-job", "0 0 0 1 1 ? 2099", null, "scheduled-user",
                () -> () -> {
                    principal.set(LoginContext.getPrincipalStack().getLast().getName());
                    transactional.set(TransactionHelper.isTransactionActive());
                    fired.countDown();
                }, Map.of());
        try (var transactions = ImperativeTransactionFacility.open(300, new MetricRegistry());
                var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any()))
                    .thenReturn(memoryProperties("CompatibilityExecutionQuartz"));
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(LegacySchedulerAutoConfiguration.class,
                            CoreSessionAccessAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=legacy",
                            "spring.quartz.wait-for-jobs-to-complete-on-shutdown=true")
                    .withBean(ClusterService.class, this::cluster)
                    .withBean(LoginService.class, () -> new LoginServiceImpl(name -> () -> name))
                    .withBean(ScheduleDefinition.class, () -> definition).run(context -> {
                assertThat(context).hasNotFailed();
                context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments());
                var service = context.getBean(LegacySpringSchedulerService.class);
                var scheduler = ((SchedulerFactoryBean) ReflectionTestUtils.getField(service, "factory")).getScheduler();
                scheduler.triggerJob(new JobKey("compatibility-job", "nuxeo"));
                assertThat(fired.await(10, TimeUnit.SECONDS)).isTrue();
                assertThat(principal).hasValue("scheduled-user");
                assertThat(transactional).isTrue();
            });
        }
    }

    @Test
    void suppliedSchedulerReplacesCompatibilityStartupAndResources() {
        var supplied = mock(SchedulerService.class);
        var scheduler = mock(Scheduler.class);
        try (var factories = mockConstruction(SchedulerFactoryBean.class, (factory, context) ->
                    when(factory.getScheduler()).thenReturn(scheduler));
                var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            runner(cluster()).withBean(SchedulerService.class, () -> supplied).run(context -> {
                assertThat(context).hasNotFailed().doesNotHaveBean("legacySchedulerService")
                        .doesNotHaveBean("initializeCompatibilityScheduler");
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
            });
            legacy.verifyNoInteractions();
            assertThat(factories.constructed()).isEmpty();
        }
        verifyNoInteractions(supplied);
    }

    @Test
    void suppliedFactoryIsPassedToTheOwnedQuartzBeanWithoutReflectiveStorageConstruction() {
        var supplied = mock(SchedulerFactory.class);
        var scheduler = mock(Scheduler.class);
        try (var factories = mockConstruction(SchedulerFactoryBean.class, (factory, ignored) ->
                    when(factory.getScheduler()).thenReturn(scheduler));
                var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any()))
                    .thenReturn(memoryProperties("SuppliedCompatibilityQuartz"));
            runner(cluster()).withBean(SchedulerFactory.class, () -> supplied).run(context -> {
                assertThat(context).hasNotFailed();
                context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments());
                verify(factories.constructed().getFirst()).setSchedulerFactory(supplied);
            });
        }
    }

    @Test
    void mongoStorageWithoutASuppliedFactoryFailsBeforeCreatingAClient() {
        var properties = memoryProperties("MissingMongoFactoryQuartz");
        properties.setProperty("org.quartz.jobStore.class", "com.novemberain.quartz.mongodb.MongoDBJobStore");
        try (var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any())).thenReturn(properties);
            runner(cluster()).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments()))
                        .hasStackTraceContaining("MongoDB Quartz storage requires an explicitly supplied scheduler factory");
            });
        }
    }

    @Test
    void disabledStartupStillClosesItsStandbyResource() throws Exception {
        var owned = new AtomicReference<Scheduler>();
        var cluster = cluster();
        try (var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any()))
                    .thenReturn(memoryProperties("StandbyCompatibilityQuartz"));
            runner(cluster).withPropertyValues("spring.quartz.auto-startup=false").run(context -> {
                assertThat(context).hasNotFailed();
                context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments());
                var service = context.getBean(LegacySpringSchedulerService.class);
                assertThat(service.hasApplicationStarted()).isFalse();
                Scheduler scheduler = ((SchedulerFactoryBean) ReflectionTestUtils.getField(service, "factory"))
                        .getScheduler();
                owned.set(scheduler);
                assertThat(scheduler.isInStandbyMode()).isTrue();
                verifyNoInteractions(cluster);
            });
            assertThat(owned.get().isShutdown()).isTrue();
        }
    }

    @Test
    void failedReconciliationClosesQuartzAndPreservesTheStartupError() {
        var cluster = cluster();
        var failure = new IllegalStateException("cluster failed");
        doThrow(failure).when(cluster).runAtomically(anyString(), any(Duration.class), any(Duration.class),
                any(Runnable.class));
        var scheduler = mock(Scheduler.class);
        try (var factories = mockConstruction(SchedulerFactoryBean.class, (factory, context) ->
                    when(factory.getScheduler()).thenReturn(scheduler));
                var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any()))
                    .thenReturn(memoryProperties("FailedCompatibilityQuartz"));
            runner(cluster).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments())).hasRootCause(failure);
                assertThat(factories.constructed()).hasSize(1);
                verify(factories.constructed().getFirst()).destroy();
            });
        }
    }

    @Test
    void duplicateSchedulesCloseTheirAlreadyInitializedQuartzResource() {
        var definition = new ScheduleDefinition("duplicate", "0 0 0 1 1 ? 2099", () -> () -> { });
        var scheduler = mock(Scheduler.class);
        try (var factories = mockConstruction(SchedulerFactoryBean.class, (factory, context) ->
                    when(factory.getScheduler()).thenReturn(scheduler));
                var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any()))
                    .thenReturn(memoryProperties("DuplicateCompatibilityQuartz"));
            runner(cluster()).withBean("first", ScheduleDefinition.class, () -> definition)
                    .withBean("second", ScheduleDefinition.class, () -> definition).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments())).hasStackTraceContaining("Duplicate schedule: duplicate");
                assertThat(factories.constructed()).hasSize(1);
                verify(factories.constructed().getFirst()).destroy();
            });
        }
    }

    @Test
    void productionSettingsKeepClusteredMongoStorageAndApplyExplicitSpringOverrides() throws Exception {
        var environment = new org.springframework.mock.env.MockEnvironment()
                .withProperty("nuxeo.mongodb.dbname", "configured")
                .withProperty("spring.quartz.properties.org.quartz.jobStore.mongoUri", "localhost:27017")
                .withProperty("spring.quartz.properties.org.quartz.threadPool.threadCount", "6")
                .withProperty("spring.quartz.scheduler-name", "OwnedCompatibilityQuartz");
        var properties = LegacySchedulerRuntimeServices.quartzProperties(environment);
        assertThat(properties).containsEntry("org.quartz.jobStore.class",
                "com.novemberain.quartz.mongodb.MongoDBJobStore")
                .containsEntry("org.quartz.jobStore.isClustered", "true")
                .containsEntry("org.quartz.jobStore.dbName", "configured")
                .containsEntry("org.quartz.jobStore.mongoUri", "mongodb://localhost:27017")
                .containsEntry("org.quartz.threadPool.threadCount", "6")
                .containsEntry("org.quartz.scheduler.instanceName", "OwnedCompatibilityQuartz");
    }

    @Test
    void compatibilityTestSettingsKeepTheSingleDaemonThreadAndRamStorage() throws Exception {
        var environment = new org.springframework.mock.env.MockEnvironment()
                .withProperty("com.hyland.openarch.runtime.testing", "true");
        var properties = LegacySchedulerRuntimeServices.quartzProperties(environment);
        assertThat(properties).containsEntry("org.quartz.threadPool.threadCount", "1")
                .containsEntry("org.quartz.threadPool.makeThreadsDaemons", "true")
                .doesNotContainKey("org.quartz.jobStore.class");
    }

    @Test
    void productionSettingsKeepTheInheritedDefaultDelimiterAndSuppliedMongoUriScheme() throws Exception {
        var environment = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.quartz.properties.org.quartz.jobStore.mongoUri", "mongodb+srv://owned.example");
        var properties = LegacySchedulerRuntimeServices.quartzProperties(environment);
        assertThat(properties).containsEntry("org.quartz.jobStore.dbName", "nuxeo")
                .containsEntry("org.quartz.jobStore.mongoUri", "mongodb+srv://owned.example");
    }

    @Test
    void lazyCompatibilitySettingsObserveOnlyTheirReceivingContextProperties() {
        runner(cluster()).run(first -> {
            assertThat(first.getBeanFactory().containsSingleton("legacyQuartzProperties")).isFalse();
            first.getEnvironment().getPropertySources().addFirst(new MapPropertySource("receiving-quartz",
                    Map.of("com.hyland.openarch.runtime.testing", "true",
                            "spring.quartz.scheduler-name", "FirstOwnedQuartz")));
            var properties = first.getBean("legacyQuartzProperties", Properties.class);
            runner(cluster()).withPropertyValues("com.hyland.openarch.runtime.testing=true",
                    "spring.quartz.scheduler-name=SecondOwnedQuartz").run(second -> {
                assertThat(second.getBean("legacyQuartzProperties", Properties.class))
                        .containsEntry("org.quartz.scheduler.instanceName", "SecondOwnedQuartz");
                assertThat(properties).containsEntry("org.quartz.scheduler.instanceName", "FirstOwnedQuartz");
            });
        });
    }

    private ApplicationContextRunner runner(ClusterService cluster) {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(LegacySchedulerAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(ClusterService.class, () -> cluster)
                .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class));
    }

    private ClusterService cluster() {
        var cluster = mock(ClusterService.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(3).run();
            return null;
        }).when(cluster).runAtomically(anyString(), any(Duration.class), any(Duration.class), any(Runnable.class));
        return cluster;
    }

    private Properties memoryProperties(String name) {
        var properties = new Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", name);
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        properties.setProperty("org.quartz.threadPool.makeThreadsDaemons", "true");
        return properties;
    }
}
