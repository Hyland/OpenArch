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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.CoreSessionServices;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.CoreSessionServiceImpl;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;

/** Spring ownership and explicit Framework exposure of the legacy session factory. */
@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacyCoreSessionServiceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(CoreSessionService.class)
    CoreSessionService legacyCoreSessionService(ObjectProvider<RepositoryManager> managers,
            ObjectProvider<CoreSessionServices> services) {
        return new CoreSessionServiceImpl(() -> managers.getObject(), () -> services.getObject());
    }

    @Bean
    LegacyServiceBinding<CoreSessionService> legacyCoreSessionServiceBinding(ObjectProvider<CoreSessionService> service) {
        return new LegacyServiceBinding<>(CoreSessionService.class, service::getObject);
    }
}
