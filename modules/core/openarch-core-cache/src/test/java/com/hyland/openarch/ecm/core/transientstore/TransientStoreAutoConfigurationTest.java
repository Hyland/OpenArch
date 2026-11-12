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
package com.hyland.openarch.ecm.core.transientstore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.BlobInfo;
import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreProvider;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreProperties;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class TransientStoreAutoConfigurationTest {

    @TempDir
    Path directory;

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class,
                    TransientStoreAutoConfiguration.class))
            .withBean(BlobProviderConfiguration.class,
                    () -> new BlobProviderConfiguration("default", TransientStoreAutoConfigurationTest::blobProvider,
                            Map.of()));

    @Test
    void storesMetadataAndBlobsThroughInjectedKeyValueAndBlobServices() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(TransientStoreService.class);
            var store = service.getStore("uploads");
            store.putParameters("entry", Map.of("name", "integration", "number", 123, "flag", true, "large", 1L << 40));
            store.putBlob("entry", new StringBlob("integration content"));
            assertThat(store.getParameter("entry", "name")).isEqualTo("integration");
            assertThat(store.getParameter("entry", "number")).isEqualTo(123L);
            assertThat(store.getParameter("entry", "flag")).isEqualTo(true);
            assertThat(store.getParameter("entry", "large")).isEqualTo(1L << 40);
            assertThat(store.getBlob("entry").getString()).isEqualTo("integration content");
            store.setCompleted("entry", true);
            assertThat(store.isCompleted("entry")).isTrue();
            assertThat(service.getStore("other").exists("entry")).isFalse();
            assertThat(service.getStore("uploads")).isSameAs(store);
            assertThat(context.getBean(TransientStoreProperties.class).ttl()).isEqualTo(4320);
            assertThat(context.getBean(TransientStoreProperties.class).ttl2()).isEqualTo(10);
        });
    }

    @Test
    void createsTransientStoreAssembly() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(TransientStoreService.class);
            service.getStore("runtime-api-free").putParameters("entry", Map.of("name", "integration"));
            assertThat(service.getStore("runtime-api-free").getParameter("entry", "name")).isEqualTo("integration");
        });
    }

    @Test
    void snapshotsDefinitionsAndPreservesNamedInheritanceAndAuthorizationDefaults() {
        var state = new ProviderState();
        var descriptor = new TransientStoreConfig("default", null, 4, 64, 12, 2,
                Map.of("inherited", "original", "overridden", "base"));
        var defaults = new TransientStoreConfiguration(descriptor, state::provider);
        descriptor.name = "changed";
        descriptor.getProperties().put("inherited", "changed");
        defaults.descriptor().getProperties().clear();
        var named = new TransientStoreConfiguration(new TransientStoreConfig("named", null, null, null,
                3, null, Map.of("overridden", "named")));
        runner.withBean("defaults", TransientStoreConfiguration.class, () -> defaults)
              .withBean("named", TransientStoreConfiguration.class, () -> named).run(context -> {
                  assertThat(context).hasNotFailed();
                  context.getBean(TransientStoreService.class).getStore("late");
                  assertThat(context.getBean(TransientStoreService.class)).isNotInstanceOf(AutoCloseable.class);
                  assertThat(state.configurations.get("named").getFirstLevelTTL()).isEqualTo(3);
                  assertThat(state.configurations.get("named").getSecondLevelTTL()).isEqualTo(2);
                  assertThat(state.configurations.get("named").getAbsoluteMaxSizeMB()).isEqualTo(64);
                  assertThat(state.configurations.get("named").getProperties())
                          .containsEntry("inherited", "original").containsEntry("overridden", "named");
                  assertThat(state.configurations.get("late").getName()).isEqualTo("late");
                  assertThat(state.configurations.get("late").getFirstLevelTTL()).isEqualTo(12);
                  assertThat(state.configurations.get("authorizationRequestStore").getFirstLevelTTL()).isEqualTo(10);
                  assertThat(state.configurations.get("authorizationRequestStore").getSecondLevelTTL()).isZero();
              });
        state.providers.forEach(provider -> verify(provider, times(1)).shutdown());
    }

    @Test
    void shutsDownFailedInitializationWithoutCachingTheCandidate() {
        TransientStoreProvider provider = mock(TransientStoreProvider.class);
        var failure = new IllegalArgumentException("initialization failure");
        doThrow(failure).when(provider).init(any());
        var configuration = new TransientStoreConfiguration(new TransientStoreConfig("broken"), () -> provider);
        runner.withBean(TransientStoreConfiguration.class, () -> configuration).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCause(failure);
        });
        verify(provider, times(1)).shutdown();
    }

    @Test
    void initializationErrorShutsDownTheCandidateAndEarlierProviders() {
        var defaults = mock(TransientStoreProvider.class);
        var broken = mock(TransientStoreProvider.class);
        var failure = new AssertionError("initialization failed");
        var cleanupFailure = new IllegalStateException("shutdown failed");
        doThrow(failure).when(broken).init(any());
        doThrow(cleanupFailure).when(broken).shutdown();
        var service = new TransientStoreServiceImpl(List.of(
                new TransientStoreConfiguration(new TransientStoreConfig("default"), () -> defaults),
                new TransientStoreConfiguration(new TransientStoreConfig("broken"), () -> broken)));
        try {
            assertThatThrownBy(service::start).isSameAs(failure).hasSuppressedException(cleanupFailure);
            assertThat(service.getStores()).isEmpty();
        } finally {
            service.stop();
        }
        verify(defaults).shutdown();
        verify(broken).shutdown();
    }

    @Test
    void shutsDownAllProvidersOnceEvenWhenOneFails() {
        var state = new ProviderState();
        var definition = new TransientStoreConfiguration(new TransientStoreConfig("default"), state::provider);
        runner.withBean(TransientStoreConfiguration.class, () -> definition).run(context -> {
            var service = context.getBean(TransientStoreServiceImpl.class);
            var late = service.getStore("late");
            var firstFailure = new IllegalStateException("first shutdown failure");
            var lastFailure = new IllegalStateException("last shutdown failure");
            doThrow(firstFailure).when(state.providers.getFirst()).shutdown();
            doThrow(lastFailure).when(state.providers.getLast()).shutdown();
            assertThatThrownBy(service::stop).isInstanceOf(RepositoryException.class)
                    .hasMessage("Transient store shutdown failed").satisfies(error -> {
                        assertThat(error.getCause()).isIn(firstFailure, lastFailure);
                        assertThat(error.getSuppressed()).containsExactly(
                                error.getCause() == firstFailure ? lastFailure : firstFailure);
                    });
            assertThat(firstFailure.getSuppressed()).isEmpty();
            assertThat(lastFailure.getSuppressed()).isEmpty();
            assertThat(service.getStores()).isEmpty();
            service.stop();
            assertThat(service.getStores()).isEmpty();
            assertThat(service.getStore("late")).isNotSameAs(late);
        });
        state.providers.forEach(provider -> verify(provider, times(1)).shutdown());
    }

    @Test
    void supportsFileBackendsWithAnInjectedDataRootAndNoEnvironmentSingleton() {
        var definition = new TransientStoreConfiguration(new TransientStoreConfig("default"),
                () -> new SimpleTransientStore(directory));
        runner.withBean(TransientStoreConfiguration.class, () -> definition).run(context -> {
            var service = context.getBean(TransientStoreService.class);
            var first = service.getStore("first");
            var second = service.getStore("second");
            first.putBlob("entry", new StringBlob("stored"));
            assertThat(first.getBlob("entry").getString()).isEqualTo("stored");
            assertThat(second.getBlob("entry")).isNull();
            assertThatThrownBy(() -> service.getStore("../escape")).isInstanceOf(RuntimeException.class)
                                                                 .hasMessageContaining("Invalid transient store name");
            assertThatThrownBy(() -> service.getStore(".")).isInstanceOf(RuntimeException.class)
                                                         .hasMessageContaining("Invalid transient store name");
            assertThatThrownBy(() -> service.getStore("first/nested")).isInstanceOf(RuntimeException.class)
                                                                    .hasMessageContaining("Invalid transient store name");
        });
    }

    @Test
    void rejectsDuplicateDefinitionsAndMissingDefaults() {
        var state = new ProviderState();
        var definition = new TransientStoreConfiguration(new TransientStoreConfig("default"), state::provider);
        runner.withBean("one", TransientStoreConfiguration.class, () -> definition)
              .withBean("two", TransientStoreConfiguration.class, () -> definition).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate transient store");
              });
        var missingDefault = new TransientStoreServiceImpl(List.of());
        try {
            assertThatThrownBy(missingDefault::start).isInstanceOf(IllegalStateException.class)
                                             .hasMessageContaining("default transient store");
        } finally {
            missingDefault.stop();
        }
        var missingFactory = new TransientStoreServiceImpl(
                List.of(new TransientStoreConfiguration(new TransientStoreConfig("default"))));
        try {
            assertThatThrownBy(missingFactory::start).isInstanceOf(RuntimeException.class)
                                             .hasMessageContaining("provider factory");
        } finally {
            missingFactory.stop();
        }
    }

    private static BlobProvider blobProvider() {
        return assertDoesNotThrow(() -> {
            BlobProvider provider = mock(BlobProvider.class);
            var blobs = new HashMap<String, Blob>();
            var counter = new AtomicInteger();
            when(provider.isTransient()).thenReturn(true);
            when(provider.writeBlob(any(Blob.class))).thenAnswer(invocation -> {
                String key = "blob-" + counter.incrementAndGet();
                blobs.put(key, invocation.getArgument(0));
                return key;
            });
            when(provider.readBlob(any(BlobInfo.class))).thenAnswer(invocation ->
                    blobs.get(invocation.<BlobInfo>getArgument(0).getKey()));
            return provider;
        });
    }

    private static class ProviderState {

        final Map<String, TransientStoreConfig> configurations = new HashMap<>();

        final List<TransientStoreProvider> providers = new ArrayList<>();

        TransientStoreProvider provider() {
            TransientStoreProvider provider = mock(TransientStoreProvider.class);
            doAnswer(invocation -> {
                TransientStoreConfig config = invocation.getArgument(0);
                configurations.put(config.getName(), new TransientStoreConfig(config));
                return null;
            }).when(provider).init(any());
            providers.add(provider);
            return provider;
        }
    }
}
