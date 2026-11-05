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
package com.hyland.openarch.rest.document.test;

import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.platform.usermanager.test.UserManagerMockTestConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.config.UserManagerResolverAutoConfiguration;
import com.hyland.openarch.rest.auth.RolesAllowedInterceptor;
import com.hyland.openarch.rest.document.ObjectMapperConfiguration;
import com.hyland.openarch.rest.exception.RepositoryExceptionController;
import com.hyland.openarch.runtime.springboot.auth.RepositoryLoginFilter;
import com.hyland.openarch.runtime.springboot.config.RuntimeModeProperties;
import com.hyland.openarch.runtime.springboot.transaction.TransactionFilter;

@TestConfiguration(proxyBeanMethods = false)
@EnableAspectJAutoProxy(proxyTargetClass = true)
@EnableConfigurationProperties(RuntimeModeProperties.class)
@Import({ UserManagerMockTestConfiguration.class, ObjectMapperConfiguration.class,
        RepositoryExceptionController.class, RolesAllowedInterceptor.class,
        RepositoryLoginFilter.class, TransactionFilter.class })
@ImportAutoConfiguration({ JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
        WebMvcAutoConfiguration.class, UserManagerResolverAutoConfiguration.class, ValidationAutoConfiguration.class })
public class NativeAPITestConfiguration {
}
