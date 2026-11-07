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
package com.hyland.openarch.rest.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.runtime.api.Framework;

class NativeIdentityApiBoundaryTest {

    @Test
    void nativeUserAndGroupApisRequireContextOwnedUserManager() {
        var users = new StaticListableBeanFactory().getBeanProvider(UserManager.class);
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new UserAPI(users).getUserById("user"))
                    .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
            assertThatThrownBy(() -> new GroupAPI(users).getGroupById("group"))
                    .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void identityApisResolveLateSuppliedUsersWithoutAnOsgiRuntime() {
        var services = new StaticListableBeanFactory();
        var users = services.getBeanProvider(UserManager.class);
        var userApi = new UserAPI(users);
        var groupApi = new GroupAPI(users);
        var manager = mock(UserManager.class);
        var principal = new com.hyland.openarch.ecm.platform.usermanager.RepositoryPrincipalImpl("user");
        when(manager.getPrincipal("user")).thenReturn(principal);
        when(manager.searchGroupsByName("group")).thenReturn(java.util.List.of());
        try (var legacy = mockStatic(Framework.class)) {
            services.addBean("users", manager);
            assertThat(userApi.getUserById("user")).isNotNull();
            assertThat(groupApi.searchGroups("group")).isEmpty();
            legacy.verifyNoInteractions();
        }
    }
}
