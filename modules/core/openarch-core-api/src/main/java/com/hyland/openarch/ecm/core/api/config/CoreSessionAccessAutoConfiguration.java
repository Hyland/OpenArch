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
package com.hyland.openarch.ecm.core.api.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;
import com.hyland.openarch.runtime.api.login.LoginService;

@AutoConfiguration
public class CoreSessionAccessAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(CoreSessionAccess.class)
    public CoreSessionAccess coreSessionAccess(ObjectProvider<CoreSessionService> sessions,
            ObjectProvider<LoginService> logins, Environment environment) {
        if ("legacy".equals(environment.getProperty("openarch.runtime.mode"))) {
            return new CoreSessionAccess(() -> sessions.getIfAvailable(LegacyCoreApiRuntimeServices::coreSessions),
                    () -> logins.getIfAvailable(LegacyCoreApiRuntimeServices::logins));
        }
        return new CoreSessionAccess(sessions::getObject, logins::getObject);
    }
}
