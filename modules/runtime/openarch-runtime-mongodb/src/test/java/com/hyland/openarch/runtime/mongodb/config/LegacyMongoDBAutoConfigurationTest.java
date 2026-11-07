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

import java.util.concurrent.atomic.AtomicReference;

import jakarta.transaction.TransactionManager;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionConfig;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionHelper;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;

class LegacyMongoDBAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(LegacyMongoDBAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void firstConsumerStartsTheOwnerAndRunnerDoesNotStartItAgain() {
        var client = mock(MongoClient.class);
        var database = mock(MongoDatabase.class);
        var configuration = new AtomicReference<MongoDBConnectionConfig>();
        when(client.getDatabase("compatibility")).thenReturn(database);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenAnswer(invocation -> {
                configuration.set(invocation.getArgument(0));
                return client;
            });
            runner.withPropertyValues("nuxeo.mongodb.dbname=compatibility",
                    "nuxeo.mongodb.server=mongodb://receiving.invalid:27017",
                    "nuxeo.mongodb.ssl=true", "nuxeo.mongodb.maxConnectionIdleTimeSec=123",
                    "nuxeo.mongodb.maxConnectionLifeTimeSec=456")
                    .withBean(TransactionManager.class, () -> mock(TransactionManager.class)).run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(MongoDBConnectionService.class);
                helper.verifyNoInteractions();
                var service = context.getBean(MongoDBConnectionService.class);
                assertThat(service.getDatabase()).isSameAs(database);
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                helper.verify(() -> MongoDBConnectionHelper.newMongoClient(any()), times(1));
                assertThat(configuration.get().server).isEqualTo("mongodb://receiving.invalid:27017");
                assertThat(configuration.get().ssl).isEqualTo("true");
                assertThat(configuration.get().maxConnectionIdleTimeSec).isEqualTo(123);
                assertThat(configuration.get().maxConnectionLifeTimeSec).isEqualTo(456);
            });
            verify(client, times(1)).close();
        }
    }

    @Test
    void bindsApplicationOverridesWithoutStartingOrClosingThem() {
        var service = mock(MongoDBConnectionService.class);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            runner.withBean(MongoDBConnectionService.class, () -> service)
                    .withPropertyValues("nuxeo.mongodb.dbname=", "nuxeo.mongodb.maxConnectionIdleTimeSec=-1")
                    .run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(MongoDBConnectionService.class)
                        .doesNotHaveBean(ApplicationRunner.class).doesNotHaveBean(RepositoryMongoDBProperties.class);
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                helper.verifyNoInteractions();
            });
        }
        verifyNoInteractions(service);
    }

    @Test
    void initializationFailureClosesTheClientAndFailsTheLookup() {
        var client = mock(MongoClient.class);
        var failure = new IllegalArgumentException("database selection failed");
        when(client.getDatabase("compatibility")).thenThrow(failure);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenReturn(client);
            runner.withPropertyValues("nuxeo.mongodb.dbname=compatibility")
                    .withBean(TransactionManager.class, () -> mock(TransactionManager.class)).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean(MongoDBConnectionService.class)).hasRootCause(failure);
            });
        }
        verify(client, times(1)).close();
    }

    @ParameterizedTest
    @ValueSource(strings = { "nuxeo.mongodb.dbname=", "nuxeo.mongodb.maxConnectionIdleTimeSec=-1" })
    void invalidReceivingSettingsFailBeforeConstructingAClient(String property) {
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            runner.withPropertyValues(property).withBean(TransactionManager.class, () -> mock(TransactionManager.class))
                    .run(context -> assertThat(context).hasFailed());
            helper.verifyNoInteractions();
        }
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
