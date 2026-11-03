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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.config.NativeCoreModelTestConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.config.SecurityServiceAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import({ NativeCoreModelTestConfiguration.class, SecurityServiceAutoConfiguration.class })
public class NativeSecurityPolicyTestConfiguration {

    @Bean
    SecurityPolicyServices policyServices(SecurityService security, TypeService types, ConfigurationService config,
            ObjectProvider<TaskService> tasks, RetentionAccessPolicy retention) {
        return new SecurityPolicyServices(security, types, config, tasks::getObject, retention);
    }

    @Bean
    ContentModelResource policySchemas() {
        return model("test-security-policy-service-schemas.json");
    }

    @Bean
    ContentModelResource policyTypes() {
        return model("test-security-policy-service-types.json");
    }

    @Bean
    ContentModelResource expressionSchemas() {
        return model("test-expression-security-policy-schemas.json");
    }

    @Bean
    ContentModelResource expressionTypes() {
        return model("test-expression-security-policy-types.json");
    }

    private ContentModelResource model(String name) {
        return new ContentModelResource(name,
                Objects.requireNonNull(getClass().getResource("/model/" + name)), false);
    }
}
