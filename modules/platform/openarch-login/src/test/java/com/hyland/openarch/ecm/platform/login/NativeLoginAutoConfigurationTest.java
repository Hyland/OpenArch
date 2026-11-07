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

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.platform.login.config.NativeLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.config.UserManagerLoginAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

class NativeLoginAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(NativeLoginAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=native")
            .withBean(PrincipalFactory.class, () -> name -> () -> name);

    @Test
    void registersLoginAutoConfigurationsFromTheOwningModule() throws Exception {
        var imports = Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"));
        assertThat(imports).contains(NativeLoginAutoConfiguration.class.getName(),
                UserManagerLoginAutoConfiguration.class.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void createsScopedLoginServiceWithoutRuntimeImplementation(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(LoginService.class);
            var login = context.getBean(LoginService.class);
            try (var system = login.loginSystem("origin")) {
                assertThat(system.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                assertThat(system.getPrincipal().getName()).isEqualTo("origin");
                try (var user = login.loginUser("native-user")) {
                    assertThat(user.getPrincipal().getName()).isEqualTo("native-user");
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
    void defaultsToNativeLoginService() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(NativeLoginAutoConfiguration.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(LoginService.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void backsOffForAnApplicationLoginService(String mode) {
        var supplied = org.mockito.Mockito.mock(LoginService.class);
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(NativeLoginAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(LoginService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(LoginService.class);
            assertThat(context.getBean(LoginService.class)).isSameAs(supplied);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void missingPrincipalOwnerFailsAtAssemblyInsteadOfInventingAFallback(String mode) {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(NativeLoginAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=" + mode)
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasRootCauseInstanceOf(
                                org.springframework.beans.factory.NoSuchBeanDefinitionException.class));
    }

    @Test
    void suppliesAReceivingLoginServiceInLegacyAssemblyMode() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(NativeLoginAutoConfiguration.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(LoginService.class));
    }
}
