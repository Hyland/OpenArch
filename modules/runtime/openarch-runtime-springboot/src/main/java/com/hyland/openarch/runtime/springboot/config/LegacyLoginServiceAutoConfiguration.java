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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacyLoginServiceAutoConfiguration {

    @Bean
    @Lazy
    @ConditionalOnMissingBean(LoginService.class)
    LoginService legacyLoginService(ObjectProvider<PrincipalFactory> factories) {
        return new LoginServiceImpl(username -> factories.getObject().createPrincipal(username));
    }

    @Bean
    LegacyServiceBinding<LoginService> legacyLoginServiceBinding(ObjectProvider<LoginService> logins) {
        return new LegacyServiceBinding<>(LoginService.class, logins::getObject);
    }
}
