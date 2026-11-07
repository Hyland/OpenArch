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
package com.hyland.openarch.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;

import io.dropwizard.metrics5.MetricRegistry;

class LegacyOpenSearchOwnershipTest {

    @Test
    void metadataRegistrationDoesNotAcquireMissingExecutionOwnersOrRuntimeProperties() {
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            runner().run(context -> {
                assertThat(context).hasNotFailed().hasBean("initializeCompatibilitySearch");
                assertThat(context.getBeanFactory().containsBeanDefinition("legacyOpenSearchService")).isTrue();
                assertThat(context.getBeanFactory().containsSingleton("legacyOpenSearchService")).isFalse();
                assertThat(context.getBeanFactory().containsSingleton("openSearchClientFactory")).isFalse();
                assertThat(context.getBean(LegacyServiceBinding.class).serviceType()).isEqualTo(OpenSearchService.class);
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void firstUseAndStartupRunnerShareTheSameOwnedServiceAndShutdownClosesItsClient() throws Exception {
        var client = mock(OpenSearchClient.class);
        var sessions = mock(CoreSessionAccess.class);
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            legacy.when(() -> LegacyOpenSearchRuntimeServices.getProperty("opensearch.reindex.bucketReadSize"))
                    .thenReturn("37");
            owners(client, sessions).run(context -> {
                assertThat(context).hasNotFailed();
                verifyNoInteractions(client, sessions);
                var binding = context.getBean(LegacyServiceBinding.class);
                var service = (OpenSearchServiceImpl) binding.resolve();
                assertThat(service.getBatchSize()).isEqualTo(37);
                assertThat(service.getClient()).isSameAs(client);
                assertThat(binding.resolve()).isSameAs(service);
                context.getBean("initializeCompatibilitySearch", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments());
                verify(client).waitForYellowStatus(any(String[].class), anyInt());
                verifyNoInteractions(sessions);
            });
        }
        verify(client).close();
    }

    @Test
    void failedFirstUseClosesTheClientAndReportsTheStartupFailure() throws Exception {
        var client = mock(OpenSearchClient.class);
        when(client.waitForYellowStatus(any(String[].class), anyInt()))
                .thenThrow(new IllegalStateException("compatibility search unavailable"));
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            owners(client, mock(CoreSessionAccess.class)).run(context -> {
                assertThat(context).hasNotFailed();
                assertThatThrownBy(() -> context.getBean("initializeCompatibilitySearch", ApplicationRunner.class)
                        .run(new DefaultApplicationArguments()))
                        .hasStackTraceContaining("compatibility search unavailable");
            });
        }
        verify(client).close();
    }

    @Test
    void applicationOverrideSuppressesDefaultFactoryAndStartupAndIsBoundWithoutWrapping() {
        var service = mock(OpenSearchService.class);
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            runner().withBean(OpenSearchService.class, () -> service).run(context -> {
                assertThat(context).hasNotFailed().doesNotHaveBean("legacyOpenSearchService")
                        .doesNotHaveBean("initializeCompatibilitySearch").doesNotHaveBean("openSearchClientFactory");
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
            });
            legacy.verifyNoInteractions();
        }
        verifyNoInteractions(service);
        runner().withPropertyValues("openarch.runtime.mode=native").run(context ->
                assertThat(context).hasNotFailed().doesNotHaveBean(LegacyServiceBinding.class)
                        .doesNotHaveBean(OpenSearchService.class));
    }

    @Test
    void suppliedParserNeedsNoPublicDefaultConstructorAndMultipleOwnersFail() {
        EmbeddingsParser parser = (blob, repository, parent, type) -> List.of();
        var client = mock(OpenSearchClient.class);
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            owners(client, mock(CoreSessionAccess.class)).withBean(EmbeddingsParser.class, () -> parser)
                    .run(context -> assertThat(context.getBean(LegacyServiceBinding.class).resolve())
                            .isInstanceOf(OpenSearchServiceImpl.class));
            owners(mock(OpenSearchClient.class), mock(CoreSessionAccess.class))
                    .withBean("firstParser", EmbeddingsParser.class, () -> parser)
                    .withBean("secondParser", EmbeddingsParser.class, () -> parser).run(context ->
                            assertThatThrownBy(() -> context.getBean(LegacyServiceBinding.class).resolve())
                                    .hasStackTraceContaining("Multiple EmbeddingsParser contributions found"));
        }
    }

    @Test
    void enabledIndexDefinitionsRejectDuplicatesButDisabledDefinitionsDoNotParticipate() {
        var first = index("duplicate", false);
        var second = index("duplicate", false);
        assertThatThrownBy(() -> OpenSearchServiceImpl.indexDefinitions(List.of(first, second)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Duplicate OpenSearch index definition: duplicate");
        second.setEnabled(false);
        assertThat(OpenSearchServiceImpl.indexDefinitions(List.of(first, second))).containsOnlyKeys("duplicate");
    }

    @Test
    void compatibilityTestModeAliasDeletionRemainsExplicit() {
        var client = mock(OpenSearchClient.class);
        var config = index("test-alias", true);
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            legacy.when(LegacyOpenSearchRuntimeServices::isTestModeSet).thenReturn(true);
            owners(client, mock(CoreSessionAccess.class)).run(context -> {
                var service = (OpenSearchServiceImpl) context.getBean(LegacyServiceBinding.class).resolve();
                reset(client);
                when(client.indexExists("test-alias")).thenReturn(true);
                service.initSearchAlias(config);
                verify(client).deleteIndex("test-alias", 300);
                legacy.verify(LegacyOpenSearchRuntimeServices::isTestModeSet);
            });
        }
    }

    @Test
    void contextsDoNotShareServicesClientsOrMetricRegistries() {
        var firstClient = mock(OpenSearchClient.class);
        var secondClient = mock(OpenSearchClient.class);
        try (var legacy = mockStatic(LegacyOpenSearchRuntimeServices.class)) {
            owners(firstClient, mock(CoreSessionAccess.class)).run(first ->
                    owners(secondClient, mock(CoreSessionAccess.class)).run(second -> {
                        var firstService = first.getBean(LegacyServiceBinding.class).resolve();
                        var secondService = second.getBean(LegacyServiceBinding.class).resolve();
                        assertThat(firstService).isNotSameAs(secondService);
                        assertThat(first.getBean(MetricRegistry.class)).isNotSameAs(second.getBean(MetricRegistry.class));
                        assertThat(((OpenSearchService) firstService).getClient()).isSameAs(firstClient);
                        assertThat(((OpenSearchService) secondService).getClient()).isSameAs(secondClient);
                    }));
        }
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(LegacyOpenSearchAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy");
    }

    private ApplicationContextRunner owners(OpenSearchClient client, CoreSessionAccess sessions) {
        return runner().withBean(MetricRegistry.class, MetricRegistry::new)
                .withBean(CoreSessionAccess.class, () -> sessions)
                .withBean("openSearchClientFactory", Supplier.class, () -> (Supplier<OpenSearchClient>) () -> client);
    }

    private OpenSearchIndexConfig index(String name, boolean aliases) {
        return new OpenSearchIndexConfig(name, "default", "doc", aliases, 1, "{}", "{}", "{}",
                new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
    }
}
