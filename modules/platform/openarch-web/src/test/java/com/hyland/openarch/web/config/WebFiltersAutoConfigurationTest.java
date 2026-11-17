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
package com.hyland.openarch.web.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.web.auth.RepositoryLoginFilter;
import com.hyland.openarch.web.transaction.TransactionFilter;

import jakarta.transaction.TransactionManager;
import jakarta.transaction.UserTransaction;

class WebFiltersAutoConfigurationTest {

    @Test
    void contributesTheRequestFilters() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(WebFiltersAutoConfiguration.class))
                .run(context -> assertThat(context).hasNotFailed()
                        .hasSingleBean(RepositoryLoginFilter.class)
                        .hasSingleBean(TransactionFilter.class)
                        .hasSingleBean(ImperativeTransactionFacility.class));
    }

    @ParameterizedTest
    @ValueSource(classes = { TransactionManager.class, UserTransaction.class, PlatformTransactionManager.class })
    <T> void rejectsTransactionManagersWithoutAnImperativeFacility(Class<T> managerType) {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(WebFiltersAutoConfiguration.class))
                .withBean(managerType, () -> mock(managerType))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                            .hasMessageContaining(ImperativeTransactionFacility.class.getName());
                });
    }

    @Test
    void doesNotRegisterFiltersThroughComponentScanning() {
        new ApplicationContextRunner()
                .withUserConfiguration(WebComponentScanConfiguration.class)
                .run(context -> assertThat(context).hasNotFailed()
                        .doesNotHaveBean(RepositoryLoginFilter.class)
                        .doesNotHaveBean(TransactionFilter.class));
    }

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = { RepositoryLoginFilter.class, TransactionFilter.class })
    static class WebComponentScanConfiguration {
    }
}
