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
package com.hyland.openarch.ecm.core.security.config;

import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.CREATE_CHILD;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.CREATE_VERSION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE_CHILD;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYTHING;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.MANAGE_LOCK;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.MANAGE_RETENTION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.MANAGE_SECURITY;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_VERSION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_WRITE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE_VERSION;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Lazy;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.api.config.RetentionAccessPolicyAutoConfiguration;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.security.PermissionConfiguration;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.security.SecurityServiceImpl;
import com.hyland.openarch.ecm.core.security.LegacySecurityServices;

@AutoConfiguration
@Import(RetentionAccessPolicyAutoConfiguration.class)
public class SecurityServiceAutoConfiguration {

    @Bean(initMethod = "start", destroyMethod = "close")
    @ConditionalOnMissingBean(SecurityService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public SecurityServiceImpl securityService(ObjectProvider<PermissionConfiguration> permissions,
            ConfigurationService configurations, TypeService types, ObjectProvider<TaskService> tasks,
            RetentionAccessPolicy retention) {
        return createService(permissions, configurations, types, tasks::getObject, retention);
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    @Lazy
    @ConditionalOnMissingBean(SecurityService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    SecurityServiceImpl legacySecurityService(ObjectProvider<PermissionConfiguration> permissions,
            ConfigurationService configurations, TypeService types, RetentionAccessPolicy retention) {
        return createService(permissions, configurations, types, LegacySecurityServices::tasks, retention);
    }

    private SecurityServiceImpl createService(ObjectProvider<PermissionConfiguration> permissions,
            ConfigurationService configurations, TypeService types, Supplier<TaskService> tasks,
            RetentionAccessPolicy retention) {
        var overrides = new LinkedHashMap<String, PermissionConfiguration>();
        permissions.orderedStream().forEach(permission -> {
            if (overrides.putIfAbsent(permission.name(), permission) != null) {
                throw new IllegalArgumentException("Duplicate permission: " + permission.name());
            }
        });
        var definitions = new LinkedHashMap<String, PermissionConfiguration>();
        List.of(EVERYTHING, CREATE_CHILD, CREATE_VERSION, DELETE, DELETE_CHILD, MANAGE_LOCK, MANAGE_RETENTION,
                READ, READ_VERSION, WRITE, WRITE_VERSION, MANAGE_SECURITY)
            .forEach(name -> definitions.put(name, new PermissionConfiguration(name)));
        definitions.put(READ_WRITE, new PermissionConfiguration(READ_WRITE, List.of(CREATE_CHILD, CREATE_VERSION,
                DELETE, DELETE_CHILD, READ, READ_VERSION, WRITE, WRITE_VERSION)));
        definitions.putAll(overrides);
        return new SecurityServiceImpl(definitions.values(), configurations, types, tasks, retention);
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<SecurityService> legacySecurityServiceBinding(ObjectProvider<SecurityService> service) {
        return new LegacyServiceBinding<>(SecurityService.class, service::getObject);
    }

    @Bean
    @Order(-200)
    @ConditionalOnBean(name = "legacySecurityService")
    ApplicationRunner legacySecurityStartup(ObjectProvider<SecurityService> service) {
        return arguments -> service.getObject();
    }
}
