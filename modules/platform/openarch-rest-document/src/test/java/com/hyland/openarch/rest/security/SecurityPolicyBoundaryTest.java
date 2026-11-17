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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;

import tools.jackson.databind.ObjectMapper;

class SecurityPolicyBoundaryTest {

    @Test
    void policyApisRequireContextOwnedRepositoryAndSecurityServices() {
        new ApplicationContextRunner().withBean(SecurityPolicyManager.class)
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("SecurityService"));
        new ApplicationContextRunner().withBean(SecurityPolicyAPI.class)
                .withBean(SecurityPolicyManager.class, () -> mock(SecurityPolicyManager.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SecurityPolicyConfigMapper.class, () -> mock(SecurityPolicyConfigMapper.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("RepositoryManager"));
        new ApplicationContextRunner().withBean(ExternalUserRelationsSecurityPolicyAPI.class)
                .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("SecurityService"));
    }
}
