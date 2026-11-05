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
package com.hyland.openarch.runtime.springboot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.security.Principal;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.springboot.config.RepositoryLoginAutoConfiguration;

class RepositoryLoginAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(RepositoryLoginAutoConfiguration.class));

    @Test
    void retainsNestedPrincipalScopesAndSystemIdentityWithoutFrameworkBootstrap() {
        Principal user = () -> "user";
        try (var legacy = mockStatic(Framework.class)) {
            runner.withPropertyValues("openarch.runtime.mode=legacy")
                    .withBean(PrincipalFactory.class, () -> name -> user).run(context -> {
                var service = context.getBean(LoginService.class);
                assertThat(LoginContext.getCurrentPrincipal()).isNull();
                try (var system = service.loginSystem()) {
                    assertThat(system.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                    assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system.getPrincipal());
                    try (var loggedIn = service.loginUser("user")) {
                        assertThat(loggedIn.getPrincipal()).isSameAs(user);
                        assertThat(LoginContext.getCurrentPrincipal()).isSameAs(user);
                    }
                    assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system.getPrincipal());
                }
                assertThat(LoginContext.getCurrentPrincipal()).isNull();
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void propagatesPrincipalFactoryRejectionWithoutChangingThePrincipalStack() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").withBean(PrincipalFactory.class, () -> name -> {
            throw new LoginException("unknown user");
        }).run(context -> {
            var service = context.getBean(LoginService.class);
            assertThatThrownBy(() -> service.loginUser("missing"))
                    .isInstanceOf(LoginException.class).hasMessage("unknown user");
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void retainsNullAndExplicitSystemUserSelection() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").withBean(PrincipalFactory.class, () -> name -> {
            throw new AssertionError("System login must not consult the principal factory");
        }).run(context -> {
            var service = context.getBean(LoginService.class);
            try (var system = service.loginUserOrSystem(null)) {
                assertThat(system.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
            }
            try (var system = service.loginUserOrSystem(LoginService.SYSTEM_USERNAME)) {
                assertThat(system.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
            }
            try (var system = service.loginSystem("original-user")) {
                assertThat(system.getPrincipal().getName()).isEqualTo("original-user");
            }
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void legacyLoginServiceRequiresAnExplicitPrincipalFactory() {
        runner.withPropertyValues("openarch.runtime.mode=legacy").run(context -> assertThat(context).hasFailed());
    }

    @Test
    void preservesAnApplicationLoginService() {
        var supplied = mock(LoginService.class);
        runner.withBean(LoginService.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(LoginService.class);
            assertThat(context.getBean(LoginService.class)).isSameAs(supplied);
        });
    }

    @Test
    void doesNotConfigureTheLegacyLoginServiceByDefault() {
        String runtimeMode = System.getProperty("openarch.runtime.mode");
        try {
            System.clearProperty("openarch.runtime.mode");
            runner.withBean(PrincipalFactory.class, () -> name -> () -> name)
                    .run(context -> assertThat(context).doesNotHaveBean(LoginService.class));
        } finally {
            if (runtimeMode == null) {
                System.clearProperty("openarch.runtime.mode");
            } else {
                System.setProperty("openarch.runtime.mode", runtimeMode);
            }
        }
    }

    @Test
    void doesNotConfigureTheLegacyLoginServiceInNativeMode() {
        runner.withPropertyValues("openarch.runtime.mode=native")
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .run(context -> assertThat(context).doesNotHaveBean(LoginService.class));
    }
}
