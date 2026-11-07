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
package com.hyland.openarch.runtime.mongodb.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.transaction.TransactionManager;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionConfig;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionHelper;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;

class LegacyMongoDBAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LegacyMongoDBAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void firstConsumerStartsTheOwnerAndRunnerDoesNotStartItAgain() {
        var client = mock(MongoClient.class);
        var database = mock(MongoDatabase.class);
        var config = new MongoDBConnectionConfig();
        config.dbname = "compatibility";
        when(client.getDatabase(config.dbname)).thenReturn(database);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(MongoDBConnectionHelper::getMongoClientConfig).thenReturn(config);
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(config)).thenReturn(client);
            runner.withBean(TransactionManager.class, () -> mock(TransactionManager.class)).run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(MongoDBConnectionService.class);
                helper.verifyNoInteractions();
                var service = context.getBean(MongoDBConnectionService.class);
                assertThat(service.getDatabase()).isSameAs(database);
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                helper.verify(MongoDBConnectionHelper::getMongoClientConfig, times(1));
                helper.verify(() -> MongoDBConnectionHelper.newMongoClient(config), times(1));
            });
            verify(client, times(1)).close();
        }
    }

    @Test
    void bindsApplicationOverridesWithoutStartingOrClosingThem() {
        var service = mock(MongoDBConnectionService.class);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            runner.withBean(MongoDBConnectionService.class, () -> service).run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(MongoDBConnectionService.class)
                        .doesNotHaveBean(ApplicationRunner.class);
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                helper.verifyNoInteractions();
            });
        }
        verifyNoInteractions(service);
    }

    @Test
    void initializationFailureClosesTheClientAndFailsTheLookup() {
        var client = mock(MongoClient.class);
        var config = new MongoDBConnectionConfig();
        config.dbname = "compatibility";
        var failure = new IllegalArgumentException("database selection failed");
        when(client.getDatabase(config.dbname)).thenThrow(failure);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(MongoDBConnectionHelper::getMongoClientConfig).thenReturn(config);
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenReturn(client);
            runner.withBean(TransactionManager.class, () -> mock(TransactionManager.class)).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean(MongoDBConnectionService.class)).hasRootCause(failure);
            });
        }
        verify(client, times(1)).close();
    }

    @Test
    void missingTransactionManagerFailsExplicitlyOnFirstLookup() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThatThrownBy(() -> context.getBean(LegacyServiceBinding.class).resolve())
                    .hasStackTraceContaining("No qualifying bean of type")
                    .hasStackTraceContaining("TransactionManager");
        });
    }

    @Test
    void nativeModeDoesNotDiscoverACompatibilityOwnerOrBinding() {
        runner.withPropertyValues("openarch.runtime.mode=native").run(context -> assertThat(context).hasNotFailed()
                .doesNotHaveBean(MongoDBConnectionService.class).doesNotHaveBean(LegacyServiceBinding.class));
    }
}
