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
package com.hyland.openarch.runtime.kv.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueStoreDescriptor;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;

class KeyValueAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(KeyValueAutoConfiguration.class));

    @Test
    void suppliesMemoryDefaultWithoutInitializingFramework() {
        assertThat(Framework.isInitialized()).isFalse();
        runner.run(context -> {
            assertThat(context).hasSingleBean(KeyValueService.class).hasSingleBean(DefaultKeyValueService.class);
            KeyValueService service = context.getBean(KeyValueService.class);
            KeyValueStore first = service.getKeyValueStore("first");
            KeyValueStore second = service.getKeyValueStore("second");
            assertThat(first).isInstanceOf(MemKeyValueStore.class).isSameAs(service.getKeyValueStore("first"));
            first.put("key", "value");
            assertThat(second.getString("key")).isNull();
            assertThat(Framework.isInitialized()).isFalse();
        });
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void worksWithoutLegacyRuntimeClassesInTheContextClassLoader() {
        runner.withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.runtime.api",
                "com.hyland.openarch.runtime.model", "com.hyland.openarch.runtime.osgi",
                "com.hyland.openarch.runtime.test")).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(KeyValueService.class);
                    assertThatExceptionOfType(ClassNotFoundException.class).isThrownBy(
                            () -> context.getClassLoader().loadClass(Framework.class.getName()));
                    KeyValueStore store = context.getBean(KeyValueService.class).getKeyValueStore("store");
                    store.put("key", "value");
                    assertThat(store.getString("key")).isEqualTo("value");
                });
    }

    @Test
    void supportsExplicitImportForRuntimeFreeApplications() {
        new ApplicationContextRunner().withUserConfiguration(ImportedConfiguration.class).run(context -> {
            assertThat(context).hasSingleBean(KeyValueService.class);
            assertThat(context.getBean(KeyValueService.class).getKeyValueStore("default"))
                    .isInstanceOf(MemKeyValueStore.class);
        });
    }

    @Test
    void applicationStoreDefinitionReplacesOnlyTheMemoryDefault() {
        runner.withUserConfiguration(CustomDefault.class).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(KeyValueService.class);
            var service = context.getBean(KeyValueService.class);
            var base = (RecordingStore) service.getKeyValueStore("default");
            var other = (RecordingStore) service.getKeyValueStore("other");
            assertThat(base.descriptor.namespace).isEqualTo("base");
            assertThat(other.descriptor.namespace).isEqualTo("other");
            assertThat(other.descriptor.properties).containsEntry("collection", "custom");
            assertThat(other.descriptor.transactional).isTrue();
        });
    }

    @Test
    void createsProvidersUsingInjectedFactoryDependencies() {
        runner.withUserConfiguration(NamedStore.class).run(context -> {
            var dependency = context.getBean(ProviderDependency.class);
            assertThat(dependency.created.get()).isZero();
            var service = context.getBean(KeyValueService.class);
            var store = (RecordingStore) service.getKeyValueStore("named");
            assertThat(store.dependency).isSameAs(dependency);
            assertThat(dependency.created.get()).isEqualTo(1);
            assertThat(store.descriptor.namespace).isEqualTo("explicit");
            assertThat(service.getKeyValueStore("default")).isExactlyInstanceOf(MemKeyValueStore.class);
        });
    }

    @Test
    void rejectsDuplicateDomainNamesEvenWhenBeanNamesAreDifferent() {
        runner.withUserConfiguration(CustomDefault.class, DuplicateDefault.class).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                                                  .hasStackTraceContaining(
                                                          "Duplicate key/value store configuration: default");
        });
    }

    @Test
    void backsOffForAnApplicationService() {
        KeyValueService custom = name -> {
            throw new UnsupportedOperationException("application-owned service");
        };
        runner.withBean("applicationKeyValueService", KeyValueService.class, () -> custom)
              .withBean("unusedStoreDefinition", KeyValueStoreConfiguration.class, () -> {
                  throw new IllegalStateException("definitions must not be resolved when service is replaced");
              }, definition -> definition.setLazyInit(true))
              .run(context -> {
                  assertThat(context).hasSingleBean(KeyValueService.class).doesNotHaveBean(DefaultKeyValueService.class);
                  assertThat(context.getBean(KeyValueService.class)).isSameAs(custom);
              });
    }

    @Test
    void ownsAndClosesProvidersWhenTheContextCloses() {
        var service = new AtomicReference<DefaultKeyValueService>();
        var store = new AtomicReference<RecordingStore>();
        runner.withUserConfiguration(CustomDefault.class).run(context -> {
            service.set(context.getBean(DefaultKeyValueService.class));
            store.set((RecordingStore) service.get().getKeyValueStore("store"));
            assertThat(store.get().closeCount).isZero();
        });
        assertThat(store.get().closeCount).isEqualTo(1);
        assertThatExceptionOfType(IllegalStateException.class).isThrownBy(
                () -> service.get().getKeyValueStore("store")).withMessage("Key/value service is closed");
    }

    @Test
    void doesNotShareProvidersAcrossContexts() {
        var previous = new AtomicReference<KeyValueStore>();
        runner.run(context -> {
            previous.set(context.getBean(KeyValueService.class).getKeyValueStore("shared"));
            previous.get().put("key", "value");
        });
        runner.run(context -> {
            KeyValueStore current = context.getBean(KeyValueService.class).getKeyValueStore("shared");
            assertThat(current).isNotSameAs(previous.get());
            assertThat(current.getString("key")).isNull();
        });
    }

    @Configuration(proxyBeanMethods = false)
    @ImportAutoConfiguration(KeyValueAutoConfiguration.class)
    static class ImportedConfiguration {
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomDefault {

        @Bean
        KeyValueStoreConfiguration customDefaultStore() {
            return new KeyValueStoreConfiguration("default", () -> new RecordingStore(null), "base",
                    Map.of("collection", "custom"), true);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class DuplicateDefault {

        @Bean
        KeyValueStoreConfiguration duplicateDefaultStore() {
            return new KeyValueStoreConfiguration("default", MemKeyValueStore::new);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class NamedStore {

        @Bean
        ProviderDependency providerDependency() {
            return new ProviderDependency();
        }

        @Bean
        KeyValueStoreConfiguration namedStore(ProviderDependency dependency) {
            return new KeyValueStoreConfiguration("named", () -> {
                dependency.created.incrementAndGet();
                return new RecordingStore(dependency);
            }, "explicit", Map.of(), false);
        }
    }

    private static class ProviderDependency {

        final AtomicInteger created = new AtomicInteger();
    }

    private static class RecordingStore extends MemKeyValueStore {

        final ProviderDependency dependency;

        KeyValueStoreDescriptor descriptor;

        int closeCount;

        RecordingStore(ProviderDependency dependency) {
            this.dependency = dependency;
        }

        @Override
        protected boolean supportsTransactions() {
            return true;
        }

        @Override
        public void initialize(KeyValueStoreDescriptor descriptor) {
            super.initialize(descriptor);
            this.descriptor = descriptor;
        }

        @Override
        public void close() {
            closeCount++;
        }
    }
}
