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
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.Blob;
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
import com.hyland.openarch.runtime.api.Framework;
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
            store.putParameters("entry", Map.of("name", "native", "number", 123, "flag", true, "large", 1L << 40));
            store.putBlob("entry", new StringBlob("native content"));
            assertThat(store.getParameter("entry", "name")).isEqualTo("native");
            assertThat(store.getParameter("entry", "number")).isEqualTo(123L);
            assertThat(store.getParameter("entry", "flag")).isEqualTo(true);
            assertThat(store.getParameter("entry", "large")).isEqualTo(1L << 40);
            assertThat(store.getBlob("entry").getString()).isEqualTo("native content");
            store.setCompleted("entry", true);
            assertThat(store.isCompleted("entry")).isTrue();
            assertThat(service.getStore("other").exists("entry")).isFalse();
            assertThat(service.getStore("uploads")).isSameAs(store);
            assertThat(context.getBean(TransientStoreProperties.class).ttl()).isEqualTo(4320);
            assertThat(context.getBean(TransientStoreProperties.class).ttl2()).isEqualTo(10);
            assertThat(Framework.isInitialized()).isFalse();
        });
    }

    @Test
    void nativeTransientStoreAssemblyDoesNotRequireTheRuntimeApiPackage() {
        runner.withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api")).run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(TransientStoreService.class);
            service.getStore("runtime-api-free").putParameters("entry", Map.of("name", "native"));
            assertThat(service.getStore("runtime-api-free").getParameter("entry", "name")).isEqualTo("native");
        });
    }

    @Test
    void compatibilityModeDefersItsSpringTransientStoreOwner() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(TransientStoreService.class);
            assertThat(context.getSourceApplicationContext().getBeanFactory()
                    .containsSingleton("legacyTransientStoreService")).isFalse();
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
    void shutsDownAllProvidersOnceEvenWhenOneFails() {
        var state = new ProviderState();
        var definition = new TransientStoreConfiguration(new TransientStoreConfig("default"), state::provider);
        runner.withBean(TransientStoreConfiguration.class, () -> definition).run(context -> {
            var service = context.getBean(TransientStorageComponent.class);
            service.getStore("late");
            doThrow(new IllegalStateException("shutdown failure")).when(state.providers.getFirst()).shutdown();
            assertThatThrownBy(service::close).isInstanceOf(RuntimeException.class).hasMessageContaining("shutdown");
            assertThatThrownBy(() -> service.getStore("late")).isInstanceOf(IllegalStateException.class);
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
            assertThat(Framework.isInitialized()).isFalse();
        });
    }

    @Test
    void rejectsDuplicateDefinitionsAndMissingNativeDefaults() {
        var state = new ProviderState();
        var definition = new TransientStoreConfiguration(new TransientStoreConfig("default"), state::provider);
        runner.withBean("one", TransientStoreConfiguration.class, () -> definition)
              .withBean("two", TransientStoreConfiguration.class, () -> definition).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate transient store");
              });
        try (var service = new TransientStorageComponent(List.of())) {
            assertThatThrownBy(service::start).isInstanceOf(IllegalStateException.class)
                                             .hasMessageContaining("default transient store");
        }
        try (var service = new TransientStorageComponent(
                List.of(new TransientStoreConfiguration(new TransientStoreConfig("default"))))) {
            assertThatThrownBy(service::start).isInstanceOf(RuntimeException.class)
                                             .hasMessageContaining("provider factory");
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
