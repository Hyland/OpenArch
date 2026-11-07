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
package com.hyland.openarch.ecm.core.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.config.CoreSessionAccessAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class CoreSessionAccessAutoConfigurationTest {

    @Test
    void compatibilityDependenciesAreDeferredAndSuppliedServicesTakePrecedence() {
        try (var legacy = mockStatic(LegacyCoreApiRuntimeServices.class)) {
            var sessions = mock(CoreSessionService.class);
            var logins = new LoginServiceImpl(name -> () -> name);
            runner().withPropertyValues("openarch.runtime.mode=legacy")
                    .withBean(CoreSessionService.class, () -> sessions)
                    .withBean(LoginService.class, () -> logins).run(context -> {
                assertThat(context).hasNotFailed();
                var access = context.getBean(CoreSessionAccess.class);
                legacy.verifyNoInteractions();
                try (var login = access.loginUserOrSystem("owner")) {
                    assertThat(login.getPrincipal().getName()).isEqualTo("owner");
                }
                access.getSystemSession("repository");
                legacy.verifyNoInteractions();
            });
        }
    }

    @Test
    void compatibilityLoginWithoutASpringBeanUsesItsExplicitAdapter() throws Exception {
        var logins = mock(LoginService.class);
        var scope = new LoginContext(() -> "owner");
        when(logins.loginUserOrSystem("owner")).thenReturn(scope);
        try (var legacy = mockStatic(LegacyCoreApiRuntimeServices.class)) {
            legacy.when(LegacyCoreApiRuntimeServices::logins).thenReturn(logins);
            runner().withPropertyValues("openarch.runtime.mode=legacy").run(context -> {
                assertThat(context).hasNotFailed();
                var access = context.getBean(CoreSessionAccess.class);
                legacy.verifyNoInteractions();
                try (var login = access.loginUserOrSystem("owner")) {
                    assertThat(login).isSameAs(scope);
                }
                legacy.verify(LegacyCoreApiRuntimeServices::logins);
            });
        }
    }

    @Test
    void nativeAccessRequiresSuppliedServicesWithoutLoadingFramework() {
        runner().withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var access = context.getBean(CoreSessionAccess.class);
                    assertThatThrownBy(() -> access.loginUserOrSystem("owner"))
                            .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
                });
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CoreSessionAccessAutoConfiguration.class));
    }
}
