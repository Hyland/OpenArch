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
package com.hyland.openarch.ecm.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.schema.config.ObjectResolverAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver;
import com.hyland.openarch.ecm.core.schema.types.resolver.DefaultObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.TestingColorResolver;

class ObjectResolverAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ObjectResolverAutoConfiguration.class))
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"));

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void buildsFreshResolversLazilyAndPreservesModeSpecificConfigurationSemantics(String mode) {
        var created = new AtomicInteger();
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(ObjectResolverFactory.class, () -> new ObjectResolverFactory("colors", () -> {
                    created.incrementAndGet();
                    return new TestingColorResolver();
                })).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverService.class);
                    assertThat(created).hasValue(0);
                    var service = context.getBean(ObjectResolverService.class);
                    var parameters = new HashMap<>(Map.of("mode", "PRIMARY"));
                    var first = service.getResolver("colors", parameters);
                    var second = service.getResolver("colors", parameters);
                    assertThat(first).isNotSameAs(second);
                    assertThat(first.fetch("RED")).isEqualTo(TestingColorResolver.PrimaryColor.RED);
                    assertThat(created).hasValue(2);
                    if ("legacy".equals(mode)) {
                        assertThat(parameters).containsEntry(ObjectResolver.NAME_KEY, "colors");
                        assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                        assertThat(service.getResolver("colors", new HashMap<>())).isNull();
                    } else {
                        assertThat(parameters).doesNotContainKey(ObjectResolver.NAME_KEY);
                        assertThat(context).doesNotHaveBean(LegacyServiceBinding.class);
                    }
                    assertThat(service.getResolver("missing", parameters)).isNull();
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void bindsApplicationOverridesRatherThanConstructingTheDefault(String mode) {
        var supplied = new DefaultObjectResolverService(List.of());
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(ObjectResolverService.class, () -> supplied).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverService.class);
                    assertThat(context.getBean(ObjectResolverService.class)).isSameAs(supplied);
                    if ("legacy".equals(mode)) {
                        assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
                    }
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void rejectsDuplicateResolverNames(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean("first", ObjectResolverFactory.class,
                        () -> new ObjectResolverFactory("colors", TestingColorResolver::new))
                .withBean("second", ObjectResolverFactory.class,
                        () -> new ObjectResolverFactory("colors", TestingColorResolver::new))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate object resolver: colors");
                });
    }
}
