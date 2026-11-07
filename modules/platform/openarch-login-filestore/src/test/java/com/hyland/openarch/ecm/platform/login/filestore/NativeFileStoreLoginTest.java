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
package com.hyland.openarch.ecm.platform.login.filestore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.security.AdministratorGroupsProvider;
import com.hyland.openarch.ecm.platform.login.config.UserManagerLoginAutoConfiguration;
import com.hyland.openarch.ecm.platform.login.filestore.config.FileStoreUsersProperties;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.ecm.platform.usermanager.config.LegacyUserManagerBindingAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.web.auth.RepositoryLoginFilter;
import com.hyland.openarch.ecm.platform.login.config.NativeLoginAutoConfiguration;

class NativeFileStoreLoginTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(FileStoreUserManagerAutoConfiguration.class,
                    UserManagerLoginAutoConfiguration.class, NativeLoginAutoConfiguration.class))
            .withUserConfiguration(StoreFixture.class).withBean(RepositoryLoginFilter.class)
            .withPropertyValues("openarch.runtime.mode=native");

    @Test
    void registersTheNativeUserManagerAutoConfigurationInItsModule() throws Exception {
        var imports = Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"));
        assertThat(imports).contains(FileStoreUserManagerAutoConfiguration.class.getName());
    }

    @Test
    void compatibilityModeUsesAndBindsTheSameTypedFileStoreOwner() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(FileStoreUserManagerAutoConfiguration.class,
                        LegacyUserManagerBindingAutoConfiguration.class))
                .withUserConfiguration(StoreFixture.class).withPropertyValues("openarch.runtime.mode=legacy")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(UserManager.class);
                    var manager = context.getBean(UserManager.class);
                    assertThat(manager.getPrincipal("alice")).isNotNull();
                    assertThat(context.getBean("legacyUserManagerBinding", LegacyServiceBinding.class).resolve())
                            .isSameAs(manager);
                    assertThat(context.getBean("legacyAdministratorGroupsBinding", LegacyServiceBinding.class).resolve())
                            .isSameAs(manager);
                });
    }

    @Test
    void bridgesAuthenticatedRequestsThroughTheActualFileStoreWithoutLegacyLookups() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.run(context -> {
                var filter = context.getBean(RepositoryLoginFilter.class);
                var manager = context.getBean(UserManager.class);
                assertThat(context.getBean(AdministratorGroupsProvider.class)).isSameAs(manager);
                var request = new MockHttpServletRequest("GET", "/");
                var response = new MockHttpServletResponse();
                var called = new AtomicBoolean();
                authenticate("alice");
                try {
                    filter.doFilter(request, response, (req, res) -> {
                        var principal = (RepositoryPrincipal) LoginContext.getCurrentPrincipal();
                        assertThat(principal.getId()).isEqualTo(manager.getPrincipal("alice").getId());
                        assertThat(request.getAttribute(RepositoryLoginFilter.AUTHENTICATED_ATTRIBUTE)).isEqualTo(true);
                        called.set(true);
                    });
                    assertThat(called).isTrue();
                    assertThat(response.getStatus()).isEqualTo(200);
                    assertThat(LoginContext.getCurrentPrincipal()).isNull();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void rejectsUnknownAuthenticatedUsersAndRestoresTheScope() {
        runner.run(context -> {
            var request = new MockHttpServletRequest("GET", "/");
            var response = new MockHttpServletResponse();
            authenticate("missing");
            try {
                context.getBean(RepositoryLoginFilter.class).doFilter(request, response, (req, res) -> {
                    throw new AssertionError("Rejected users must not reach the application");
                });
                assertThat(response.getStatus()).isEqualTo(401);
                assertThat(LoginContext.getCurrentPrincipal()).isNull();
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private static void authenticate(String username) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(username, null, List.of()));
    }

    @Configuration(proxyBeanMethods = false)
    static class StoreFixture {
        @Bean
        UserStoreLoader userStoreLoader(ResourceLoader resources) {
            var properties = new FileStoreUsersProperties();
            properties.setFile("classpath:test-users.yml");
            return new UserStoreLoader(properties, resources);
        }
    }
}
