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
package com.hyland.openarch.ecm.core.config;

import java.util.Objects;

import javax.security.auth.login.LoginException;

import jakarta.transaction.TransactionManager;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;

import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;

/** Test authentication and optional borrowed-manager wiring around the production native core assembly. */
@Configuration(proxyBeanMethods = false)
@ImportAutoConfiguration(NativeCoreServicesAutoConfiguration.class)
public class NativeRepositoryTestConfiguration {

    @Bean
    PrincipalFactory principalFactory() {
        return name -> {
            throw new LoginException("This repository fixture only enables system logins");
        };
    }

    @Bean
    LoginServiceImpl loginService(PrincipalFactory principals) {
        return new LoginServiceImpl(principals);
    }

    @Bean(destroyMethod = "")
    @ConditionalOnMissingBean(TransactionManager.class)
    TransactionManager existingImperativeTransactionManager() {
        return Objects.requireNonNull(RepositoryContainer.getTransactionManager(),
                "The test must install the existing imperative transaction facility");
    }
}
