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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.jtajca.config.RepositoryTransactionAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBComponent;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionConfig;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionHelper;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;

class RepositoryMongoDBAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(RepositoryTransactionAutoConfiguration.class, RepositoryMongoDBAutoConfiguration.class));

    @Test
    void ownsOneClientAndClosesItWithTheContext() {
        MongoClient client = mock(MongoClient.class);
        MongoDatabase database = mock(MongoDatabase.class);
        when(client.getDatabase("native_test")).thenReturn(database);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenReturn(client);
            runner.withPropertyValues("nuxeo.mongodb.dbname=native_test").run(context -> {
                assertThat(context).hasSingleBean(MongoDBConnectionService.class);
                var service = context.getBean(MongoDBConnectionService.class);
                assertThat(service.getClient()).isSameAs(client);
                assertThat(service.getDatabase()).isSameAs(database);
                assertThat(Framework.isInitialized()).isFalse();
            });
            verify(client, times(1)).close();
            helper.verify(() -> MongoDBConnectionHelper.newMongoClient(any()), times(1));
            helper.verify(MongoDBConnectionHelper::getMongoClientConfig, times(0));
        }
    }

    @Test
    void bindsExistingSettingsWithoutCopyingThemIntoSystemProperties() {
        MongoClient client = mock(MongoClient.class);
        var configuration = new AtomicReference<MongoDBConnectionConfig>();
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenAnswer(invocation -> {
                configuration.set(invocation.getArgument(0));
                return client;
            });
            runner.withPropertyValues("nuxeo.mongodb.server=mongodb://example.invalid:27017",
                    "nuxeo.mongodb.dbname=native_test", "nuxeo.mongodb.ssl=true",
                    "nuxeo.mongodb.truststore.path=test-truststore", "nuxeo.mongodb.truststore.password=test-password",
                    "nuxeo.mongodb.maxConnectionIdleTimeSec=123", "nuxeo.mongodb.maxConnectionLifeTimeSec=456")
                  .run(context -> {
                      assertThat(context).hasNotFailed();
                      MongoDBConnectionConfig config = configuration.get();
                      assertThat(config.server).isEqualTo("mongodb://example.invalid:27017");
                      assertThat(config.ssl).isEqualTo("true");
                      assertThat(config.trustStorePath).isEqualTo("test-truststore");
                      assertThat(config.trustStorePassword).isEqualTo("test-password");
                      assertThat(config.maxConnectionIdleTimeSec).isEqualTo(123);
                      assertThat(config.maxConnectionLifeTimeSec).isEqualTo(456);
                      var properties = context.getBean(RepositoryMongoDBProperties.class);
                      assertThat(properties.toString()).doesNotContain("test-password", "example.invalid");
                      assertThat(properties.truststore().toString()).doesNotContain("test-password");
                  });
        }
    }

    @Test
    void rejectsInvalidSettingsBeforeCreatingAClient() {
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            runner.withPropertyValues("nuxeo.mongodb.dbname=", "nuxeo.mongodb.maxConnectionIdleTimeSec=-1")
                  .run(context -> assertThat(context).hasFailed());
            helper.verifyNoInteractions();
        }
    }

    @Test
    void closesTheClientWhenInitializationFailsAndPreservesTheCause() {
        MongoClient client = mock(MongoClient.class);
        var failure = new IllegalArgumentException("database selection failed");
        var closeFailure = new IllegalStateException("client close failed");
        when(client.getDatabase("native_test")).thenThrow(failure);
        doThrow(closeFailure).when(client).close();
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenReturn(client);
            runner.withPropertyValues("nuxeo.mongodb.dbname=native_test").run(context -> {
                assertThat(context).hasFailed();
                assertThat(context.getStartupFailure()).hasRootCause(failure);
                assertThat(failure.getSuppressed()).containsExactly(closeFailure);
            });
            verify(client, times(1)).close();
        }
    }

    @Test
    void backsOffForAnApplicationConnectionService() {
        MongoDBConnectionService service = mock(MongoDBConnectionService.class);
        runner.withBean(MongoDBConnectionService.class, () -> service).run(context -> {
            assertThat(context).hasSingleBean(MongoDBConnectionService.class).doesNotHaveBean(MongoDBComponent.class);
            assertThat(context.getBean(MongoDBConnectionService.class)).isSameAs(service);
        });
    }

    @Test
    void doesNotCreateNativeInfrastructureInLegacyMode() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RepositoryMongoDBAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(MongoDBConnectionService.class));
    }
}
