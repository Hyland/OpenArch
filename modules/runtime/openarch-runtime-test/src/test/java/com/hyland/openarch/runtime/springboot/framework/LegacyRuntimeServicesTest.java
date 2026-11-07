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
package com.hyland.openarch.runtime.springboot.framework;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.beans.factory.ObjectProvider;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.mockito.MockProvider;
import com.hyland.openarch.runtime.springboot.OpenArchApplication;
import com.hyland.openarch.runtime.springboot.application.loader.SpringBootFrameworkLoader;
import com.hyland.openarch.runtime.springboot.config.LegacyRuntimeServicesConfiguration;
import com.hyland.openarch.runtime.test.RuntimeHarnessImpl;
import com.hyland.openarch.runtime.test.runner.ServiceProvider;

import com.google.inject.Guice;

public class LegacyRuntimeServicesTest {

    @Inject
    KeyValueService injectedLegacyService;

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(LegacyRuntimeServicesConfiguration.class, KeyValueAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    private RuntimeHarnessImpl harness;

    @BeforeEach
    void startHarness() throws Exception {
        SpringBootFrameworkLoader.stop();
        harness = new RuntimeHarnessImpl(getClass());
        harness.start();
        harness.fireFrameworkStarted();
    }

    @AfterEach
    void stopHarness() {
        if (harness != null) {
            harness.stop();
        }
    }

    @Test
    void sharesTheSpringStoreWithFrameworkAndGuiceWithoutComponentRegistration() {
        withBridge(context -> {
            Guice.createInjector(binder -> binder.bind(KeyValueService.class)
                    .toProvider(new ServiceProvider<>(KeyValueService.class))).injectMembers(this);
            KeyValueService springService = context.getBean(KeyValueService.class);
            assertThat(springService).isInstanceOf(DefaultKeyValueService.class)
                                     .isSameAs(Framework.getService(KeyValueService.class));
            KeyValueStore store = springService.getKeyValueStore("shared");
            assertThat(store).isSameAs(injectedLegacyService.getKeyValueStore("shared"));
            store.put("key", "value");
            assertThat(Framework.getService(KeyValueService.class).getKeyValueStore("shared").getString("key"))
                    .isEqualTo("value");
            assertThat(Framework.getRuntime().getComponentManager().getServices())
                    .doesNotContain(KeyValueService.class.getName());
        });
    }

    @Test
    void componentRestartDoesNotReplaceSpringStoresAndContextClosureDoesCloseThem() {
        var owner = new AtomicReference<KeyValueService>();
        withBridge(context -> {
            KeyValueService service = context.getBean(KeyValueService.class);
            owner.set(service);
            KeyValueStore previous = service.getKeyValueStore("restarted");
            previous.put("key", "value");
            Framework.getRuntime().getComponentManager().restart(false);
            assertThat(Framework.getService(KeyValueService.class)).isSameAs(service);
            KeyValueStore current = service.getKeyValueStore("restarted");
            assertThat(current).isSameAs(previous);
            assertThat(current.getString("key")).isEqualTo("value");
        });
        assertThatThrownBy(() -> owner.get().getKeyValueStore("after-context-close"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("closed");
    }

    @Test
    void preservesMockProviderChainingAndUnmappedServices() {
        withBridge(context -> {
            KeyValueService real = context.getBean(KeyValueService.class);
            var mocks = new MockProvider();
            mocks.installSelf();
            try {
                assertThat(Framework.getService(KeyValueService.class)).isSameAs(real);
                KeyValueService replacement = name -> null;
                mocks.bind(KeyValueService.class, replacement);
                assertThat(Framework.getService(KeyValueService.class)).isSameAs(replacement);
                mocks.clearBindings();
                assertThat(Framework.getService(KeyValueService.class)).isSameAs(real);
                assertThat(Framework.getService(Runnable.class)).isNull();
            } finally {
                mocks.uninstallSelf();
            }
        });
    }

    @Test
    void routesLegacyLookupToAnApplicationProvidedService() {
        runner.withUserConfiguration(ApplicationService.class).run(context -> {
            try {
                OpenArchApplication.setRuntimeServiceProvider(context);
                KeyValueService service = context.getBean(KeyValueService.class);
                assertThat(service).isInstanceOf(DefaultKeyValueService.class)
                                   .isSameAs(Framework.getService(KeyValueService.class));
                assertThat(Framework.getService(KeyValueService.class).getKeyValueStore("custom"))
                        .isSameAs(service.getKeyValueStore("custom"));
            } finally {
                Framework.getRuntime().setServiceProvider(null);
            }
        });
    }

    @Test
    void acceptsTypedStoreContributionsInCompatibilityMode() {
        runner.withBean(KeyValueStoreConfiguration.class,
                () -> new KeyValueStoreConfiguration("custom", MemKeyValueStore::new)).run(context -> {
                    assertThat(context).hasNotFailed();
                    var store = context.getBean(KeyValueService.class).getKeyValueStore("custom");
                    store.put("key", "value");
                    assertThat(store.getString("key")).isEqualTo("value");
                });
    }

    @Test
    void limitsTheBridgeToExplicitlyRegisteredTypes() {
        KeyValueService service = name -> null;
        var provider = new SpringRuntimeServiceProvider(Map.of(KeyValueService.class, service));
        assertThat(provider.getService(KeyValueService.class)).isSameAs(service);
        assertThat(provider.getService(Runnable.class)).isNull();
        assertThatThrownBy(() -> new SpringRuntimeServiceProvider(Map.of(Runnable.class, service)))
                .isInstanceOf(ClassCastException.class);
    }

    @Test
    void resolvesExplicitSpringBindingThroughRealFrameworkWithoutEagerConstruction() {
        runner.withUserConfiguration(BoundService.class).run(context -> {
            try {
                OpenArchApplication.setRuntimeServiceProvider(context);
                var resolutions = context.getBean(AtomicInteger.class);
                assertThat(resolutions.get()).isZero();
                var service = Framework.getService(Runnable.class);
                assertThat(service).isSameAs(context.getBean(Runnable.class));
                assertThat(Framework.getService(Runnable.class)).isSameAs(service);
                assertThat(resolutions.get()).isEqualTo(1);
                assertThat(Framework.getRuntime().getComponentManager().getServices())
                        .doesNotContain(Runnable.class.getName());
            } finally {
                Framework.getRuntime().setServiceProvider(null);
            }
        });
    }

    @Test
    void rejectsDuplicateOrMissingExplicitServiceBindings() {
        var binding = new LegacyServiceBinding<>(Runnable.class, () -> () -> {});
        assertThatThrownBy(() -> new SpringRuntimeServiceProvider(Map.of(), List.of(binding, binding)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Duplicate legacy Spring service binding");
        assertThatThrownBy(() -> new SpringRuntimeServiceProvider(Map.of(Runnable.class, (Runnable) () -> {}),
                List.of(binding))).isInstanceOf(IllegalStateException.class);
        var missing = new SpringRuntimeServiceProvider(Map.of(),
                List.of(new LegacyServiceBinding<>(Runnable.class, () -> null)));
        assertThatThrownBy(() -> missing.getService(Runnable.class)).isInstanceOf(NullPointerException.class)
                .hasMessageContaining("No Spring service for legacy binding");
    }

    private void withBridge(Consumer<AssertableApplicationContext> test) {
        runner.run(context -> {
            try {
                OpenArchApplication.setRuntimeServiceProvider(context);
                test.accept(context);
            } finally {
                Framework.getRuntime().setServiceProvider(null);
            }
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class ApplicationService {

        @Bean
        DefaultKeyValueService applicationKeyValueService() {
            return new DefaultKeyValueService(List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class BoundService {

        @Bean
        AtomicInteger resolutions() {
            return new AtomicInteger();
        }

        @Bean
        @Lazy
        Runnable boundService(AtomicInteger resolutions) {
            resolutions.incrementAndGet();
            return () -> {};
        }

        @Bean
        LegacyServiceBinding<Runnable> boundServiceBinding(ObjectProvider<Runnable> service) {
            return new LegacyServiceBinding<>(Runnable.class, service::getObject);
        }
    }
}
