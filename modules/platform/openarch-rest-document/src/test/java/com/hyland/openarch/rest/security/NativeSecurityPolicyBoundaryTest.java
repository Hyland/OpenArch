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
package com.hyland.openarch.rest.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;

import tools.jackson.databind.ObjectMapper;

class NativeSecurityPolicyBoundaryTest {

    @Test
    void nativePolicyApisRequireContextOwnedRepositoryAndSecurityServices() {
        var services = new StaticListableBeanFactory();
        var environment = new MockEnvironment().withProperty("openarch.runtime.mode", "native");
        var manager = new SecurityPolicyManager(services.getBeanProvider(SecurityService.class), environment);
        var policyApi = new SecurityPolicyAPI(mock(SecurityPolicyManager.class), new ObjectMapper(),
                mock(SecurityPolicyConfigMapper.class), services.getBeanProvider(RepositoryManager.class), environment);
        var relationsApi = new ExternalUserRelationsSecurityPolicyAPI(
                services.getBeanProvider(RepositoryManager.class), services.getBeanProvider(SecurityService.class),
                environment);

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(manager::getSecurityService)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("SecurityService bean is required in native mode");
            assertThatThrownBy(policyApi::getRepositoryManager)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("RepositoryManager bean is required in native mode");
            assertThatThrownBy(() -> relationsApi.doGet("repository", "policy"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("RepositoryManager bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }
}
