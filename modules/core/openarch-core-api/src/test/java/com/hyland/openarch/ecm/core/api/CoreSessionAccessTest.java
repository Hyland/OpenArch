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
package com.hyland.openarch.ecm.core.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class CoreSessionAccessTest {

    @Test
    void requiresAnExplicitCallerAndDoesNotInventATestModePrincipal() {
        var sessions = mock(CoreSessionService.class);
        var access = new CoreSessionAccess(() -> sessions, () -> new LoginServiceImpl(name -> () -> name));
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> access.getSession("repo")).isInstanceOf(RepositoryException.class)
                    .hasMessageContaining("login() missing");
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void privilegedFailuresRestoreTheCallerAndRetainTheOrigin() {
        var sessions = mock(CoreSessionService.class);
        var systemSession = mock(CoreSession.class);
        var caller = mock(RepositoryPrincipal.class);
        when(caller.getId()).thenReturn("caller");
        when(sessions.createCoreSession("repo", new SystemPrincipal("caller"))).thenReturn(systemSession);
        var access = new CoreSessionAccess(() -> sessions, () -> new LoginServiceImpl(name -> caller));
        try (var legacy = mockStatic(Framework.class); var login = new LoginContext(caller)) {
            assertThatThrownBy(() -> access.doPrivileged("repo", session -> {
                assertThat(session).isSameAs(systemSession);
                assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                throw new IllegalStateException("operation failed");
            })).hasMessage("operation failed");
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller);
            access.getSession("repo");
            verify(sessions).createCoreSession("repo", caller);
            legacy.verifyNoInteractions();
        }
    }
}
