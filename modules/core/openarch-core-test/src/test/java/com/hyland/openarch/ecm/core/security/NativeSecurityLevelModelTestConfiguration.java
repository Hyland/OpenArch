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
package com.hyland.openarch.ecm.core.security;

import java.util.Objects;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.TypeService;

@TestConfiguration(proxyBeanMethods = false)
class NativeSecurityLevelModelTestConfiguration {

    @Bean
    SecurityPolicyServices policyValidationServices(SecurityService security, TypeService types,
            ConfigurationService configurations, ObjectProvider<TaskService> tasks, RetentionAccessPolicy retention) {
        return new SecurityPolicyServices(security, types, configurations, tasks::getObject, retention);
    }

    @Bean
    ContentModelResource securityLevelSchemas() {
        return model("test-security-level-security-policy-schemas.json");
    }

    @Bean
    ContentModelResource securityLevelTypes() {
        return model("test-security-level-security-policy-types.json");
    }

    private static ContentModelResource model(String name) {
        return new ContentModelResource(name, Objects.requireNonNull(
                NativeSecurityLevelModelTestConfiguration.class.getResource("/model/" + name)), false);
    }
}
