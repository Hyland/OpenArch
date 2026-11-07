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
package com.hyland.openarch.ecm.platform.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.platform.login.UserManagerPrincipalFactory;
import com.hyland.openarch.ecm.platform.login.config.LoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.config.UserManagerLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

class LoginAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LoginAutoConfiguration.class))

            .withBean(PrincipalFactory.class, () -> name -> () -> name);

    @Test
    void discoversLoginAutoConfigurationsAndCreatesTheirBeans() {
        discoveredAutoConfigurations(LoginAutoConfiguration.class.getName(),
                UserManagerLoginAutoConfiguration.class.getName())
                .withBean(UserManager.class, () -> Mockito.mock(UserManager.class))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(LoginService.class);
                    assertThat(context).hasSingleBean(UserManagerPrincipalFactory.class);
                });
    }

    @Test
    void createsScopedLoginService() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(LoginService.class);
            var login = context.getBean(LoginService.class);
            try (var system = login.loginSystem("origin")) {
                assertThat(system.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                assertThat(system.getPrincipal().getName()).isEqualTo("origin");
                try (var user = login.loginUser("test-user")) {
                    assertThat(user.getPrincipal().getName()).isEqualTo("test-user");
                    assertThat(LoginContext.getCurrentPrincipal()).isSameAs(user.getPrincipal());
                }
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system.getPrincipal());
                var failingLogin = new LoginServiceImpl(name -> {
                    throw new IllegalStateException("principal failure");
                });
                try (var failing = failingLogin.loginSystem()) {
                    assertThatThrownBy(() -> failingLogin.loginUser("unknown")).isInstanceOf(IllegalStateException.class)
                            .hasMessage("principal failure");
                    assertThat(LoginContext.getCurrentPrincipal()).isSameAs(failing.getPrincipal());
                }
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system.getPrincipal());
            }
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void defaultsToLoginService() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(LoginAutoConfiguration.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(LoginService.class));
    }

    @Test
    void backsOffForAnApplicationLoginService() {
        var supplied = Mockito.mock(LoginService.class);
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LoginAutoConfiguration.class))

                .withBean(LoginService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(LoginService.class);
            assertThat(context.getBean(LoginService.class)).isSameAs(supplied);
        });
    }

    @Test
    void missingPrincipalOwnerFailsAtAssemblyInsteadOfInventingAFallback() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(LoginAutoConfiguration.class))

                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasRootCauseInstanceOf(
                                NoSuchBeanDefinitionException.class));
    }

    private static ApplicationContextRunner discoveredAutoConfigurations(String... included) {
        var exclusions = ImportCandidates.load(AutoConfiguration.class,
                Thread.currentThread().getContextClassLoader()).getCandidates().stream()
                .filter(candidate -> !List.of(included).contains(candidate)).collect(Collectors.joining(","));
        return new ApplicationContextRunner().withUserConfiguration(AutoConfigurationDiscovery.class)
                .withPropertyValues("spring.autoconfigure.exclude=" + exclusions);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigurationDiscovery {
    }

}
