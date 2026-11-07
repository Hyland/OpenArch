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
package com.hyland.openarch.ecm.core.api.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.Framework;

class RepositoryManagerAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(RepositoryManagerAutoConfiguration.class))
            .withClassLoader(new FilteredClassLoader(Framework.class));

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void preservesOrderedFallbackAndExplicitDefaultSelection(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode).withUserConfiguration(Repositories.class).run(context -> {
            var service = context.getBean(RepositoryManager.class);
            assertThat(service.getRepositoryNames()).containsExactly("earlier", "later");
            assertThat(service.getDefaultRepositoryName()).isEqualTo("earlier");
            context.getBean("later", Repository.class).setDefault(true);
            assertThat(service.getDefaultRepositoryName()).isEqualTo("later");
            service.getRepositoryNames().clear();
            assertThat(service.getRepositoryNames()).containsExactly("earlier", "later");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void preservesTheNamedDefaultRuleAndImperativeReplacement(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
              .withBean("repository", Repository.class, () -> repository("default")).run(context -> {
            var service = context.getBean(RepositoryManager.class);
            assertThat(service.getDefaultRepositoryName()).isEqualTo("default");
            var replacement = repository("default");
            service.addRepository(replacement);
            assertThat(service.getRepository("default")).isSameAs(replacement);
            assertThat(service.getRepositoryNames()).containsExactly("default");
        });
    }

    @Test
    void rejectsDuplicateNativeDefinitions() {
        runner.withBean("first", Repository.class, () -> repository("duplicate"))
              .withBean("second", Repository.class, () -> repository("duplicate")).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate repository: duplicate");
              });
    }

    @Test
    void emptyMetadataDoesNotInventARepository() {
        runner.run(context -> {
            var service = context.getBean(RepositoryManager.class);
            assertThat(service.getRepositoryNames()).isEmpty();
            assertThat(service.getRepository("missing")).isNull();
            assertThatThrownBy(service::getDefaultRepository).hasMessage("No repository defined");
        });
    }

    @Test
    void ownsIndependentMetadataAcrossContexts() {
        runner.run(first -> runner.run(second -> {
            var firstService = first.getBean(RepositoryManager.class);
            var secondService = second.getBean(RepositoryManager.class);
            firstService.addRepository(repository("only-first"));
            assertThat(secondService.getRepositoryNames()).isEmpty();
        }));
    }

    @Test
    void backsOffForAnApplicationManager() {
        var supplied = mock(RepositoryManager.class);
        runner.withBean(RepositoryManager.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(RepositoryManager.class);
            assertThat(context.getBean(RepositoryManager.class)).isSameAs(supplied);
        });
    }

    private static Repository repository(String name) {
        return new Repository(name, name, false, false, null, new PoolConfiguration());
    }

    @Test
    void compatibilityBackendsAndFrameworkConsumersShareTheSpringManager() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
            var service = context.getBean(RepositoryManager.class);
            assertThat(service.getRepositoryNames()).isEmpty();
            var binding = (LegacyServiceBinding<?>) context.getBean("legacyRepositoryManagerBinding");
            assertThat(binding.serviceType()).isEqualTo(RepositoryManager.class);
            assertThat(binding.resolve()).isSameAs(service);
            var registered = repository("registered");
            service.addRepository(registered);
            assertThat(service.getDefaultRepository()).isSameAs(registered);
            assertThat(binding.resolve()).isSameAs(service);
            assertThat(((RepositoryManager) binding.resolve()).getRepositoryNames()).containsExactly("registered");
        });
    }

    @Test
    void compatibilityBindingsRespectApplicationManagerOverrides() {
        var supplied = mock(RepositoryManager.class);
        runner.withPropertyValues("openarch.runtime.mode=legacy")
              .withBean("suppliedRepositoryManager", RepositoryManager.class, () -> supplied).run(context -> {
                  assertThat(context).hasNotFailed().hasSingleBean(RepositoryManager.class);
                  assertThat(context).doesNotHaveBean("repositoryManager");
                  var binding = (LegacyServiceBinding<?>) context.getBean("legacyRepositoryManagerBinding");
                  assertThat(binding.resolve()).isSameAs(supplied);
              });
    }

    @Configuration(proxyBeanMethods = false)
    static class Repositories {
        @Bean
        @Order(20)
        Repository later() {
            return repository("later");
        }

        @Bean
        @Order(10)
        Repository earlier() {
            return repository("earlier");
        }
    }
}
