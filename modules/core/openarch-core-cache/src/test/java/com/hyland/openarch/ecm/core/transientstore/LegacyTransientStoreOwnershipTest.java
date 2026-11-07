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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreProvider;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;

class LegacyTransientStoreOwnershipTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TransientStoreAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void firstLookupStartsTypedProvidersAndContextClosureShutsThemDown() {
        var providers = new ArrayList<TransientStoreProvider>();
        var owner = new AtomicReference<TransientStoreService>();
        try (var framework = mockStatic(Framework.class)) {
            runner.withBean(KeyValueService.class, () -> mock(KeyValueService.class))
                    .withBean(TransientStoreConfiguration.class, () -> new TransientStoreConfiguration(
                            new TransientStoreConfig("default"), () -> {
                                var provider = mock(TransientStoreProvider.class);
                                providers.add(provider);
                                return provider;
                            })).run(context -> {
                                assertThat(context).hasNotFailed().hasSingleBean(TransientStoreService.class);
                                assertThat(providers).isEmpty();
                                owner.set(context.getBean(TransientStoreService.class));
                                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(owner.get());
                                assertThat(providers).hasSize(2);
                                context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                                assertThat(providers).hasSize(2);
                                owner.get().getStore("named");
                                assertThat(providers).hasSize(3);
                                framework.verifyNoInteractions();
                            });
        }
        for (var provider : providers) {
            verify(provider, times(1)).init(any());
            verify(provider, times(1)).shutdown();
        }
        assertThatThrownBy(() -> owner.get().getStore("named")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("closed");
    }

    @Test
    void applicationOverrideIsBoundWithoutCreatingDefaultProviders() {
        var supplied = mock(TransientStoreService.class);
        runner.withBean(TransientStoreService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(TransientStoreService.class)
                    .doesNotHaveBean(ApplicationRunner.class).doesNotHaveBean(TransientStorageComponent.class);
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
    }
}
