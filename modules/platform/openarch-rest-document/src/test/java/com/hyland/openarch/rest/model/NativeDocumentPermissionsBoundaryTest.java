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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.rest.acl.ACEMapper;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.acl.DocumentPermissionsAPI;
import com.hyland.openarch.rest.acl.PermissionsManager;
import com.hyland.openarch.rest.acl.PermissionsMapper;
import com.hyland.openarch.rest.document.DocumentManager;
import com.hyland.openarch.runtime.api.Framework;

class NativeDocumentPermissionsBoundaryTest {

    @Test
    void nativePermissionApiRequiresSpringRepositoryManagerWithoutFrameworkFallback() {
        var services = new StaticListableBeanFactory();
        var api = new DocumentPermissionsAPI(mock(DocumentManager.class), mock(PermissionsManager.class),
                mock(ACLMapper.class), mock(PermissionsMapper.class),
                services.getBeanProvider(SecurityService.class), services.getBeanProvider(RepositoryService.class),
                services.getBeanProvider(UserManager.class), services.getBeanProvider(RepositoryManager.class),
                services.getBeanProvider(CoreSessionAccess.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> api.getDocumentFullEffectiveACL("document", List.of(), "repository"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("RepositoryManager bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void nativeAceMappingRequiresSpringUserManagerWithoutFrameworkFallback() {
        var services = new StaticListableBeanFactory();
        var mapper = new ACEMapper(services.getBeanProvider(UserManager.class),
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));
        var ace = ACE.builder().user("user").permission("Read").isGranted(true).build();

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> mapper.acesToAceDTOs(List.of(ace)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("UserManager bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }
}
