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
package com.hyland.openarch.rest.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;


import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACEMapper;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.acl.DocumentPermissionsAPI;
import com.hyland.openarch.rest.acl.PermissionsManager;
import com.hyland.openarch.rest.acl.PermissionsMapper;
import com.hyland.openarch.rest.document.DocumentManager;

class DocumentPermissionsBoundaryTest {

    @Test
    void permissionApiRequiresSpringRepositoryManager() {
        new ApplicationContextRunner()
                .withBean(DocumentPermissionsAPI.class)
                .withBean(DocumentManager.class, () -> mock(DocumentManager.class))
                .withBean(PermissionsManager.class, () -> mock(PermissionsManager.class))
                .withBean(ACLMapper.class, () -> mock(ACLMapper.class))
                .withBean(PermissionsMapper.class, () -> mock(PermissionsMapper.class))
                .withBean(SecurityService.class, () -> mock(SecurityService.class))
                .withBean(RepositoryService.class, () -> mock(RepositoryService.class))
                .withBean(UserManager.class, () -> mock(UserManager.class))
                .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("RepositoryManager"));
    }

    @Test
    void aceMappingRequiresSpringUserManager() {
        new ApplicationContextRunner().withBean(ACEMapper.class)
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class).hasMessageContaining("UserManager"));
    }
}
