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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.quartz.SchedulerException;
import org.quartz.SchedulerFactory;
import org.quartz.impl.StdSchedulerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.quartz.NativeMongoSchedulerFactory;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;
import com.novemberain.quartz.mongodb.MongoDBJobStore;

class LegacyMongoQuartzAutoConfigurationTest {

    @Test
    void compatibilityFactoryIsDeferredAndUsesTheSuppliedClientAndConfiguredDatabase() {
        var properties = properties();
        var connections = mock(MongoDBConnectionService.class);
        var client = mock(MongoClient.class);
        var database = mock(MongoDatabase.class);
        when(connections.getClient()).thenReturn(client);
        when(client.getDatabase("quartz-owned")).thenReturn(database);
        try (var stores = mockConstruction(MongoDBJobStore.class)) {
            runner(properties).withBean(MongoDBConnectionService.class, () -> connections).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBeanFactory().containsSingleton("compatibilitySchedulerFactory")).isFalse();
                verifyNoInteractions(connections, client, database);
                var factory = context.getBean(SchedulerFactory.class);
                assertThat(factory).isInstanceOf(NativeMongoSchedulerFactory.class);
                assertThat(factory.getAllSchedulers()).isEmpty();
                verifyNoInteractions(connections, client, database);
                properties.setProperty("org.quartz.jobStore.collectionPrefix", "changed");
                var scheduler = factory.getScheduler();
                try {
                    assertThat(scheduler.getSchedulerName()).isEqualTo("CompatibilityTypedMongoQuartz");
                    assertThat(scheduler.isInStandbyMode()).isTrue();
                    assertThat(factory.getAllSchedulers()).containsExactly(scheduler);
                    assertThat(stores.constructed()).hasSize(1);
                    var store = stores.constructed().getFirst();
                    verify(store).setIsClustered(true);
                    verify(store).setCollectionPrefix("owned");
                    verify(store).setJobDataAsBase64(true);
                    verify(client).getDatabase("quartz-owned");
                    verify(connections).getClient();
                } finally {
                    scheduler.shutdown(true);
                }
                verify(stores.constructed().getFirst()).shutdown();
            });
            verify(client, never()).close();
        }
    }

    @Test
    void memoryAndCustomQuartzSettingsDoNotAcquireAMongoConnection() {
        var properties = properties();
        properties.keySet().removeIf(key -> key.toString().startsWith("org.quartz.jobStore."));
        properties.setProperty("org.quartz.jobStore.class", "org.quartz.simpl.RAMJobStore");
        runner(properties).run(context -> {
            assertThat(context).hasNotFailed();
            var factory = context.getBean(SchedulerFactory.class);
            assertThat(factory).isInstanceOf(StdSchedulerFactory.class);
            var scheduler = factory.getScheduler();
            try {
                assertThat(scheduler.getMetaData().getThreadPoolSize()).isEqualTo(1);
                assertThat(scheduler.getMetaData().isJobStoreSupportsPersistence()).isFalse();
            } finally {
                scheduler.shutdown(true);
            }
        });
    }

    @Test
    void missingDatabaseOrConnectionFailsRatherThanConstructingAnImplicitClient() {
        var properties = properties();
        properties.remove("org.quartz.jobStore.dbName");
        runner(properties).run(context -> assertThatThrownBy(() -> context.getBean(SchedulerFactory.class))
                .hasStackTraceContaining("MongoDB Quartz storage requires org.quartz.jobStore.dbName"));
        runner(properties()).run(context -> assertThatThrownBy(() -> context.getBean(SchedulerFactory.class).getScheduler())
                .hasStackTraceContaining("MongoDBConnectionService"));
    }

    @Test
    void failedStoreInitializationStopsTheSchedulerThreadAndOwnedStore() {
        var failure = new IllegalStateException("store initialization failed");
        var database = mock(MongoDatabase.class);
        var properties = properties();
        properties.setProperty("org.quartz.scheduler.threadName", "FailedOwnedQuartzThread");
        try (var stores = mockConstruction(MongoDBJobStore.class, (store, ignored) ->
                doThrow(failure).when(store).initialize(any(), any()))) {
            var factory = new NativeMongoSchedulerFactory(() -> database, properties, "FailedOwnedQuartz");
            assertThatThrownBy(factory::getScheduler).isInstanceOf(SchedulerException.class).hasCause(failure);
            verify(stores.constructed().getFirst()).shutdown();
            assertThat(Thread.getAllStackTraces().keySet()).noneMatch(thread ->
                    thread.isAlive() && thread.getName().equals("FailedOwnedQuartzThread"));
        }
    }

    @Test
    void applicationFactoriesWinAndUnselectedModesDoNotCreateCompatibilityResources() {
        var supplied = mock(SchedulerFactory.class);
        runner(properties()).withBean(SchedulerFactory.class, () -> supplied).run(context ->
                assertThat(context).hasNotFailed().doesNotHaveBean("compatibilitySchedulerFactory"));
        runner(properties()).withPropertyValues("openarch.runtime.mode=native").run(context ->
                assertThat(context).hasNotFailed().doesNotHaveBean(SchedulerFactory.class));
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(LegacyMongoQuartzAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy").run(context ->
                        assertThat(context).hasNotFailed().doesNotHaveBean(SchedulerFactory.class));
        verifyNoInteractions(supplied);
    }

    private ApplicationContextRunner runner(Properties properties) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LegacyMongoQuartzAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .withBean("legacyQuartzProperties", Properties.class, () -> properties);
    }

    private Properties properties() {
        var properties = new Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", "CompatibilityTypedMongoQuartz");
        properties.setProperty("org.quartz.scheduler.instanceId", "compatibility-node");
        properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
        properties.setProperty("org.quartz.scheduler.makeSchedulerThreadDaemon", "true");
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        properties.setProperty("org.quartz.threadPool.makeThreadsDaemons", "true");
        properties.setProperty("org.quartz.jobStore.class", "com.novemberain.quartz.mongodb.MongoDBJobStore");
        properties.setProperty("org.quartz.jobStore.dbName", "quartz-owned");
        properties.setProperty("org.quartz.jobStore.collectionPrefix", "owned");
        properties.setProperty("org.quartz.jobStore.isClustered", "true");
        properties.setProperty("org.quartz.jobStore.jobDataAsBase64", "true");
        return properties;
    }
}
