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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.platform.login.config.UserManagerLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.ecm.platform.login.config.NativeLoginAutoConfiguration;

class UserManagerLoginAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(UserManagerLoginAutoConfiguration.class, NativeLoginAutoConfiguration.class))
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withPropertyValues("openarch.runtime.mode=native");

    @Test
    void resolvesUsersUnderASystemScopeAndRestoresTheCaller() {
        var manager = mock(UserManager.class);
        var user = mock(RepositoryPrincipal.class);
        when(manager.getPrincipal("user")).thenAnswer(invocation -> {
            assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
            return user;
        });
        runner.withBean(UserManager.class, () -> manager).run(context -> {
            var logins = context.getBean(LoginService.class);
            try (var caller = logins.loginPrincipal(() -> "caller")) {
                try (var loggedIn = logins.loginUser("user")) {
                    assertThat(loggedIn.getPrincipal()).isSameAs(user);
                    assertThat(LoginContext.getCurrentPrincipal()).isSameAs(user);
                }
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
            }
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void rejectsUnknownUsersWithoutLeakingTheSystemScope() {
        runner.withBean(UserManager.class, () -> mock(UserManager.class)).run(context -> {
            var logins = context.getBean(LoginService.class);
            try (var caller = logins.loginPrincipal(() -> "caller")) {
                assertThatThrownBy(() -> logins.loginUser("missing"))
                        .isInstanceOf(LoginException.class).hasMessage("principal missing does not exist");
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
            }
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void doesNotInventAPrincipalWhenNativeUserManagerConfigurationIsMissing() {
        runner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void respectsAnApplicationPrincipalFactoryWithoutRequiringAUserManager() {
        PrincipalFactory supplied = name -> () -> name;
        runner.withBean(PrincipalFactory.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(PrincipalFactory.class);
            assertThat(context.getBean(PrincipalFactory.class)).isSameAs(supplied);
        });
    }

    @Test
    void compatibilityPrincipalFactoryUsesSuppliedSpringLoginOwnership() {
        var manager = mock(UserManager.class);
        runner.withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(UserManager.class, () -> manager)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(PrincipalFactory.class)
                            .hasSingleBean(LoginService.class);
                    assertThat(context.getBean(PrincipalFactory.class))
                            .isInstanceOf(LegacyUserManagerPrincipalFactory.class);
                    org.mockito.Mockito.verifyNoInteractions(manager);
                    assertThatThrownBy(() -> context.getBean(PrincipalFactory.class).createPrincipal("owner"))
                            .isInstanceOf(LoginException.class).hasMessage("principal owner does not exist");
                    assertThat(LoginContext.getCurrentPrincipal()).isNull();
                });
    }

    @Test
    void compatibilityFactoryUsesSuppliedOwnersAndRestoresTheCallerScope() {
        var manager = mock(UserManager.class);
        var principal = mock(com.hyland.openarch.ecm.core.api.RepositoryPrincipal.class);
        when(manager.getPrincipal("owner")).thenAnswer(invocation -> {
            assertThat(LoginContext.getCurrentPrincipal())
                    .isInstanceOf(com.hyland.openarch.runtime.api.login.LoginServiceImpl.SystemID.class);
            return principal;
        });
        var logins = new com.hyland.openarch.runtime.api.login.LoginServiceImpl(name -> () -> name);
        runner.withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(UserManager.class, () -> manager)
                .withBean(LoginService.class, () -> logins)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var factory = context.getBean(PrincipalFactory.class);
                    try (var caller = logins.loginPrincipal(() -> "caller")) {
                        assertThat(factory.createPrincipal("owner")).isSameAs(principal);
                        assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
                        assertThatThrownBy(() -> factory.createPrincipal("missing"))
                                .isInstanceOf(LoginException.class).hasMessage("principal missing does not exist");
                        assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
                    }
                    assertThat(LoginContext.getCurrentPrincipal()).isNull();
                });
    }
}
