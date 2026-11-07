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
package com.hyland.openarch.ecm.platform.login.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.platform.login.UserManagerPrincipalFactory;
import com.hyland.openarch.ecm.platform.login.LegacyUserManagerPrincipalFactory;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.ecm.platform.usermanager.config.UserManagerResolverAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginService;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;

@AutoConfiguration
@Import(UserManagerResolverAutoConfiguration.class)
public class UserManagerLoginAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    @ConditionalOnMissingBean(PrincipalFactory.class)
    public UserManagerPrincipalFactory userManagerPrincipalFactory(UserManager manager,
            ObjectProvider<LoginService> logins) {
        return new UserManagerPrincipalFactory(manager, () -> logins.getObject().loginSystem());
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    @ConditionalOnMissingBean(PrincipalFactory.class)
    PrincipalFactory legacyUserManagerPrincipalFactory(ObjectProvider<UserManager> managers,
            ObjectProvider<LoginService> logins) {
        return new LegacyUserManagerPrincipalFactory(managers::getIfAvailable, () -> logins.getObject().loginSystem());
    }
}
