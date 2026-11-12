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
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.schema.config.ObjectResolverAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverServiceImpl;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.TestingColorResolver;

class ObjectResolverAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ObjectResolverAutoConfiguration.class))
            ;

    @Test
    void permitsAnEmptyFactoryCatalog() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverService.class);
            assertThat(context.getBean(ObjectResolverService.class).getResolver("missing", Map.of())).isNull();
        });
    }

    @Test
    void buildsFreshResolversLazilyWithoutMutatingCallerParameters() {
        var created = new AtomicInteger();
        runner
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
                    assertThat(parameters).doesNotContainKey(ObjectResolver.NAME_KEY);
                    assertThat(service.getResolver("missing", parameters)).isNull();
                });
    }

    @Test
    void returnsNullForRejectedParametersWithoutMutatingTheCallerOrAffectingLaterResolvers() {
        runner.withBean(ObjectResolverFactory.class,
                () -> new ObjectResolverFactory("colors", TestingColorResolver::new)).run(context -> {
                    var service = context.getBean(ObjectResolverService.class);
                    var parameters = new HashMap<>(Map.of("mode", "REMOVED"));
                    assertThat(service.getResolver("colors", parameters)).isNull();
                    assertThat(parameters).containsExactlyEntriesOf(Map.of("mode", "REMOVED"));
                    assertThat(service.getResolver("colors", Map.of("mode", "PRIMARY")).fetch("RED"))
                            .isEqualTo(TestingColorResolver.PrimaryColor.RED);
                });
    }

    @Test
    void bindsApplicationOverridesRatherThanConstructingTheDefault() {
        var supplied = new ObjectResolverServiceImpl(List.of());
        runner
                .withBean(ObjectResolverService.class, () -> supplied).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverService.class);
                    assertThat(context.getBean(ObjectResolverService.class)).isSameAs(supplied);
                });
    }

    @Test
    void rejectsDuplicateResolverNames() {
        runner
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
