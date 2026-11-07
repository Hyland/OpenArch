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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class CoreSessionAccessTest {

    @Test
    void requiresAnExplicitCallerAndDoesNotInventATestModePrincipal() {
        var sessions = mock(CoreSessionService.class);
        var access = new CoreSessionAccess(() -> sessions, () -> new LoginServiceImpl(name -> () -> name));
        assertThatThrownBy(() -> access.getSession("repo")).isInstanceOf(RepositoryException.class)
                .hasMessageContaining("login() missing");
        verifyNoInteractions(sessions);
    }

    @Test
    void systemAccessForwardsDefaultRepositoryResolutionAndRetainsTheOrigin() {
        var sessions = mock(CoreSessionService.class);
        var session = mock(CoreSession.class);
        when(sessions.createCoreSession(null, new SystemPrincipal("origin"))).thenReturn(session);
        var access = new CoreSessionAccess(() -> sessions, () -> {
            throw new AssertionError("Explicit system session access does not acquire a login");
        });
        assertThat(access.getSystemSession(null, "origin")).isSameAs(session);
        verify(sessions).createCoreSession(null, new SystemPrincipal("origin"));
    }

    @Test
    void privilegedFailuresRestoreTheCallerAndRetainTheOrigin() {
        var sessions = mock(CoreSessionService.class);
        var systemSession = mock(CoreSession.class);
        var caller = mock(RepositoryPrincipal.class);
        when(caller.getId()).thenReturn("caller");
        when(sessions.createCoreSession("repo", new SystemPrincipal("caller"))).thenReturn(systemSession);
        var access = new CoreSessionAccess(() -> sessions, () -> new LoginServiceImpl(name -> caller));
        try (var login = new LoginContext(caller)) {
            assertThatThrownBy(() -> access.doPrivileged("repo", session -> {
                assertThat(session).isSameAs(systemSession);
                assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                throw new IllegalStateException("operation failed");
            })).hasMessage("operation failed");
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller);
            access.getSession("repo");
            verify(sessions).createCoreSession("repo", caller);
        }
    }

    @Test
    void borrowedAdministratorSessionsRetainTheirIdentityAndRestoreAnUnprivilegedCaller() {
        var sessions = mock(CoreSessionService.class);
        var borrowed = mock(CoreSession.class);
        var administrator = mock(RepositoryPrincipal.class);
        when(administrator.isAdministrator()).thenReturn(true);
        when(borrowed.getPrincipal()).thenReturn(administrator);
        var caller = mock(RepositoryPrincipal.class);
        var access = new CoreSessionAccess(() -> sessions, () -> new LoginServiceImpl(name -> caller));
        try (var login = new LoginContext(caller)) {
            assertThatThrownBy(() -> access.doPrivileged(borrowed, session -> {
                assertThat(session).isSameAs(borrowed);
                assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
                throw new IllegalStateException("borrowed operation failed");
            })).hasMessage("borrowed operation failed");
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller);
            verifyNoInteractions(sessions);
        }
    }

    @Test
    void borrowedUserSessionsUseTheirOwnerRatherThanTheWorkerIdentityAsTheOrigin() {
        var sessions = mock(CoreSessionService.class);
        var borrowed = mock(CoreSession.class);
        var owner = mock(RepositoryPrincipal.class);
        when(owner.getId()).thenReturn("owner");
        when(borrowed.getPrincipal()).thenReturn(owner);
        when(borrowed.getRepositoryName()).thenReturn("repo");
        var privileged = mock(CoreSession.class);
        when(sessions.createCoreSession("repo", new SystemPrincipal("owner"))).thenReturn(privileged);
        var worker = mock(RepositoryPrincipal.class);
        when(worker.getId()).thenReturn("worker");
        var access = new CoreSessionAccess(() -> sessions, () -> new LoginServiceImpl(name -> worker));
        try (var login = new LoginContext(worker)) {
            String result = access.doPrivilegedResult(borrowed, session -> {
                assertThat(session).isSameAs(privileged);
                assertThat(RepositoryPrincipal.getCurrent().getActingId()).isEqualTo("owner");
                return "result";
            });
            assertThat(result).isEqualTo("result");
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(worker);
        }
    }

    @Test
    void borrowedAdministratorSessionsDoNotReplaceAnAlreadyPrivilegedCaller() {
        var sessions = mock(CoreSessionService.class);
        var borrowed = mock(CoreSession.class);
        var owner = mock(RepositoryPrincipal.class);
        when(owner.isAdministrator()).thenReturn(true);
        when(borrowed.getPrincipal()).thenReturn(owner);
        var caller = mock(RepositoryPrincipal.class);
        when(caller.isAdministrator()).thenReturn(true);
        var access = new CoreSessionAccess(() -> sessions, () -> {
            throw new AssertionError("A privileged caller does not need another login");
        });
        try (var login = new LoginContext(caller)) {
            access.doPrivileged(borrowed, session -> {
                assertThat(session).isSameAs(borrowed);
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller);
            });
            verifyNoInteractions(sessions);
        }
    }
}
