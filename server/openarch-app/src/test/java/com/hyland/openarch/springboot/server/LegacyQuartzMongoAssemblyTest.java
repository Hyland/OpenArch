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
package com.hyland.openarch.springboot.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Properties;
import java.util.UUID;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.scheduler.LegacySchedulerRuntimeServices;
import com.hyland.openarch.ecm.core.scheduler.LegacySpringSchedulerService;
import com.hyland.openarch.ecm.core.scheduler.config.LegacySchedulerAutoConfiguration;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.quartz.config.LegacyMongoQuartzAutoConfiguration;
import com.mongodb.client.MongoClients;

class LegacyQuartzMongoAssemblyTest {

    @Test
    @EnabledIfSystemProperty(named = "native.community.mongodb.server", matches = ".+")
    void compatibilityQuartzOwnsItsStoreButLeavesTheSuppliedMongoClientOpen() {
        String databaseName = "quartz_owned_" + UUID.randomUUID().toString().replace("-", "");
        var properties = new Properties();
        properties.setProperty("org.quartz.scheduler.instanceName", databaseName);
        properties.setProperty("org.quartz.scheduler.instanceId", "assembly-node");
        properties.setProperty("org.quartz.scheduler.makeSchedulerThreadDaemon", "true");
        properties.setProperty("org.quartz.threadPool.threadCount", "1");
        properties.setProperty("org.quartz.threadPool.makeThreadsDaemons", "true");
        properties.setProperty("org.quartz.jobStore.class", "com.novemberain.quartz.mongodb.MongoDBJobStore");
        properties.setProperty("org.quartz.jobStore.dbName", databaseName);
        properties.setProperty("org.quartz.jobStore.collectionPrefix", "owned");
        var cluster = mock(ClusterService.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(3).run();
            return null;
        }).when(cluster).runAtomically(any(String.class), any(Duration.class), any(Duration.class), any(Runnable.class));
        try (var client = MongoClients.create(System.getProperty("native.community.mongodb.server"));
                var legacy = mockStatic(LegacySchedulerRuntimeServices.class)) {
            var database = client.getDatabase(databaseName);
            var connections = mock(MongoDBConnectionService.class);
            when(connections.getClient()).thenReturn(client);
            legacy.when(() -> LegacySchedulerRuntimeServices.quartzProperties(any())).thenReturn(properties);
            try {
                new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(
                        LegacySchedulerAutoConfiguration.class, LegacyMongoQuartzAutoConfiguration.class))
                        .withPropertyValues("openarch.runtime.mode=legacy")
                        .withBean(ClusterService.class, () -> cluster)
                        .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                        .withBean(MongoDBConnectionService.class, () -> connections).run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeanFactory().containsSingleton("compatibilitySchedulerFactory")).isFalse();
                    legacy.verifyNoInteractions();
                    context.getBean("initializeCompatibilityScheduler", ApplicationRunner.class)
                            .run(new DefaultApplicationArguments());
                    assertThat(context.getBean(LegacySpringSchedulerService.class).hasApplicationStarted()).isTrue();
                });
                assertThat(database.runCommand(new Document("ping", 1)).getDouble("ok")).isEqualTo(1d);
            } finally {
                database.drop();
            }
        }
    }
}
