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
package com.hyland.openarch.runtime.springboot.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

class LegacyLoginServiceOwnershipTest {

    @Test
    void typedFactoriesAreDeferredUntilUserLoginAndBindingRetainsTheSpringOwner() {
        var constructed = new AtomicInteger();
        runner().withBean("principalFactory", PrincipalFactory.class, () -> {
            constructed.incrementAndGet();
            return name -> () -> name;
        }, definition -> definition.setLazyInit(true)).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBeanFactory().containsSingleton("legacyLoginService")).isFalse();
            var binding = context.getBean(LegacyServiceBinding.class);
            var service = (LoginService) binding.resolve();
            assertThat(binding.resolve()).isSameAs(service);
            assertThat(constructed).hasValue(0);
            try (var system = service.loginSystem("origin")) {
                assertThat(system.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                assertThat(system.getPrincipal().getName()).isEqualTo("origin");
                assertThat(constructed).hasValue(0);
                try (var user = service.loginUser("owner")) {
                    assertThat(user.getPrincipal().getName()).isEqualTo("owner");
                    assertThat(constructed).hasValue(1);
                }
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system.getPrincipal());
            }
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void suppliedServiceIsBoundWithoutCreatingADefaultOrPrincipalFactory() {
        var supplied = mock(LoginService.class);
        runner().withBean(LoginService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean("legacyLoginService");
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
        verifyNoInteractions(supplied);
    }

    @Test
    void runtimeOnlySystemLoginDoesNotInventAUserPrincipal() {
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            var logins = context.getBean(LoginService.class);
            try (var system = logins.loginSystem()) {
                assertThat(system.getPrincipal().getName()).isEqualTo(LoginService.SYSTEM_USERNAME);
                assertThatThrownBy(() -> logins.loginUser("unconfigured"))
                        .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system.getPrincipal());
            }
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
        });
    }

    @Test
    void compatibilityDefaultsAreExcludedFromNativeContexts() {
        runner().withPropertyValues("openarch.runtime.mode=native").run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(LoginService.class)
                    .doesNotHaveBean(LegacyServiceBinding.class);
        });
    }

    @Test
    void loginRegistryClassesXmlAndManifestRegistrationAreRetired() throws Exception {
        var runtime = Path.of("../openarch-runtime/src/main");
        assertThat(runtime.resolve("resources/OSGI-INF/login-service.xml")).doesNotExist();
        assertThat(runtime.resolve("java/com/hyland/openarch/runtime/api/login/LegacyLoginServiceComponent.java"))
                .doesNotExist();
        assertThat(runtime.resolve("java/com/hyland/openarch/runtime/api/login/PrincipalFactoryDescriptor.java"))
                .doesNotExist();
        assertThat(Files.readString(runtime.resolve("resources/META-INF/MANIFEST.MF")))
                .doesNotContain("login-service.xml");
        assertThat(Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .contains(LegacyLoginServiceAutoConfiguration.class.getName());
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(LegacyLoginServiceAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy");
    }
}
