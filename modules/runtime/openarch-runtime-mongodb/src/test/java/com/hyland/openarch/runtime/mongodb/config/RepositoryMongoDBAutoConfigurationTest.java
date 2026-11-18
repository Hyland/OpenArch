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
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionServiceImpl;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionConfig;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionHelper;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;

class RepositoryMongoDBAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ImperativeTransactionAutoConfiguration.class, RepositoryMongoDBAutoConfiguration.class));

    @Test
    void ownsOneClientAndClosesItWithTheContext() {
        MongoClient client = mock(MongoClient.class);
        MongoDatabase database = mock(MongoDatabase.class);
        when(client.getDatabase("integration_test")).thenReturn(database);
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenReturn(client);
            runner.withPropertyValues("nuxeo.mongodb.dbname=integration_test").run(context -> {
                assertThat(context).hasSingleBean(MongoDBConnectionService.class);
                var service = context.getBean(MongoDBConnectionService.class);
                assertThat(service).isNotInstanceOf(AutoCloseable.class);
                assertThat(service.getClient()).isSameAs(client);
                assertThat(service.getDatabase()).isSameAs(database);
            });
            verify(client, times(1)).close();
            helper.verify(() -> MongoDBConnectionHelper.newMongoClient(any()), times(1));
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
            runner.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                    new SystemEnvironmentPropertySource("testMongo-systemEnvironment", Map.of(
                            "NUXEO_MONGODB_MAXCONNECTIONIDLETIMESEC", "123",
                            "NUXEO_MONGODB_MAXCONNECTIONLIFETIMESEC", "456"))))
                  .withPropertyValues("nuxeo.mongodb.server=mongodb://example.invalid:27017",
                    "nuxeo.mongodb.dbname=integration_test", "nuxeo.mongodb.ssl=true",
                    "nuxeo.mongodb.truststore.path=test-truststore", "nuxeo.mongodb.truststore.password=test-password")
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

    @ParameterizedTest
    @ValueSource(strings = { "", " \t " })
    void blankEnvironmentSettingsRetainTheExistingDefaults(String blank) {
        var client = mock(MongoClient.class);
        var configuration = new AtomicReference<MongoDBConnectionConfig>();
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenAnswer(invocation -> {
                configuration.set(invocation.getArgument(0));
                return client;
            });
            runner.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
                    new SystemEnvironmentPropertySource("testMongo-systemEnvironment", Map.ofEntries(
                            Map.entry("NUXEO_MONGODB_SERVER", blank),
                            Map.entry("NUXEO_MONGODB_DBNAME", blank),
                            Map.entry("NUXEO_MONGODB_SSL", blank),
                            Map.entry("NUXEO_MONGODB_TRUSTSTORE_PATH", blank),
                            Map.entry("NUXEO_MONGODB_TRUSTSTORE_PASSWORD", blank),
                            Map.entry("NUXEO_MONGODB_TRUSTSTORE_TYPE", blank),
                            Map.entry("NUXEO_MONGODB_KEYSTORE_PATH", blank),
                            Map.entry("NUXEO_MONGODB_KEYSTORE_PASSWORD", blank),
                            Map.entry("NUXEO_MONGODB_KEYSTORE_TYPE", blank),
                            Map.entry("NUXEO_MONGODB_MAXCONNECTIONIDLETIMESEC", blank),
                            Map.entry("NUXEO_MONGODB_MAXCONNECTIONLIFETIMESEC", blank)))))
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        var config = configuration.get();
                        assertThat(config.server).isEqualTo("localhost:27017");
                        assertThat(config.dbname).isEqualTo("nuxeo");
                        assertThat(config.ssl).isEqualTo("false");
                        assertThat(config.trustStorePath).isEmpty();
                        assertThat(config.trustStorePassword).isEmpty();
                        assertThat(config.trustStoreType).isEqualTo("JKS");
                        assertThat(config.keyStorePath).isEmpty();
                        assertThat(config.keyStorePassword).isEmpty();
                        assertThat(config.keyStoreType).isEqualTo("JKS");
                        assertThat(config.maxConnectionIdleTimeSec).isEqualTo(600);
                        assertThat(config.maxConnectionLifeTimeSec).isEqualTo(3600);
                    });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "nuxeo.mongodb.maxConnectionIdleTimeSec=-1",
            "nuxeo.mongodb.maxConnectionLifeTimeSec=-1", "nuxeo.mongodb.maxConnectionIdleTimeSec=invalid",
            "nuxeo.mongodb.ssl=invalid" })
    void rejectsInvalidSettingsBeforeCreatingAClient(String property) {
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            runner.withPropertyValues(property)
                  .run(context -> assertThat(context).hasFailed());
            helper.verifyNoInteractions();
        }
    }

    @Test
    void closesTheClientWhenInitializationFailsAndPreservesTheCause() {
        MongoClient client = mock(MongoClient.class);
        var failure = new IllegalArgumentException("database selection failed");
        var closeFailure = new IllegalStateException("client close failed");
        when(client.getDatabase("integration_test")).thenThrow(failure);
        doThrow(closeFailure).when(client).close();
        try (var helper = mockStatic(MongoDBConnectionHelper.class)) {
            helper.when(() -> MongoDBConnectionHelper.newMongoClient(any())).thenReturn(client);
            runner.withPropertyValues("nuxeo.mongodb.dbname=integration_test").run(context -> {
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
            assertThat(context).hasSingleBean(MongoDBConnectionService.class).doesNotHaveBean(MongoDBConnectionServiceImpl.class);
            assertThat(context.getBean(MongoDBConnectionService.class)).isSameAs(service);
        });
    }

}
