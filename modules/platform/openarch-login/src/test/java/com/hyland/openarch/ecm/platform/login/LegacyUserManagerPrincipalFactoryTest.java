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
package com.hyland.openarch.ecm.platform.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import javax.security.auth.login.LoginException;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.ecm.platform.usermanager.UserManager;

class LegacyUserManagerPrincipalFactoryTest {

    @Test
    void resolvesUsersThroughTheExistingPrivilegedCompatibilityScope() throws Exception {
        var manager = mock(UserManager.class);
        var principal = mock(RepositoryPrincipal.class);
        when(manager.getPrincipal("owner")).thenAnswer(invocation -> {
            assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
            return principal;
        });
        var logins = new LoginServiceImpl(name -> () -> name);
        try (var legacy = mockStatic(Framework.class)) {
            var factory = new LegacyUserManagerPrincipalFactory(() -> manager, logins::loginSystem);
            legacy.verifyNoInteractions();
            assertThat(factory.createPrincipal("owner")).isSameAs(principal);
            assertThatThrownBy(() -> factory.createPrincipal("missing")).isInstanceOf(LoginException.class)
                    .hasMessage("principal missing does not exist");
            assertThat(LoginContext.getCurrentPrincipal()).isNull();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void standaloneCompatibilityWithoutAUserManagerRetainsItsOriginalPrincipalFallback() throws Exception {
        try (var legacy = mockStatic(Framework.class)) {
            var factory = new LegacyUserManagerPrincipalFactory(() -> null, () -> {
                throw new AssertionError("Standalone compatibility must not acquire a login owner");
            });
            legacy.verifyNoInteractions();
            assertThat(factory.createPrincipal("owner").getName()).isEqualTo("owner");
            legacy.verifyNoInteractions();
        }
    }
}
