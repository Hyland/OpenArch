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

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.api.config.CoreSessionAccessAutoConfiguration;

class CoreSessionAccessAutoConfigurationTest {

    @Test
    void bootDiscoversSessionAccessWithoutACoreBundleImport() {
        String exclusions = String.join(",", ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader())
                .getCandidates().stream().filter(name -> !name.equals(CoreSessionAccessAutoConfiguration.class.getName()))
                .toList());
        new ApplicationContextRunner().withUserConfiguration(Discovery.class)
                .withPropertyValues("spring.autoconfigure.exclude=" + exclusions)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(CoreSessionAccess.class));
    }

    @Test
    void accessRequiresSuppliedServices() {
        runner()
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var access = context.getBean(CoreSessionAccess.class);
                    assertThatThrownBy(() -> access.loginUserOrSystem("owner"))
                            .isInstanceOf(NoSuchBeanDefinitionException.class);
                });
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CoreSessionAccessAutoConfiguration.class));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Discovery {
    }
}
