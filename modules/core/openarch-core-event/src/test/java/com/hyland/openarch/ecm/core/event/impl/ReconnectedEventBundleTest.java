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
package com.hyland.openarch.ecm.core.event.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class ReconnectedEventBundleTest {

    @Test
    void sessionlessBundlesDoNotResolveRepositoryOwners() {
        var source = new EventBundleImpl();
        source.push(new EventImpl("generic", new EventContextImpl(null, null)));
        var bundle = new ReconnectedEventBundleImpl(source, "listener", () -> {
            throw new AssertionError("Sessionless events must not resolve repository owners");
        });
        assertThat(bundle.peek().getName()).isEqualTo("generic");
        assertThat(bundle.peek().getContext().getCoreSession()).isNull();
        bundle.disconnect();
    }

    @Test
    void resolvesOneReceivingOwnerForARepositoryBatch() {
        var fixture = new Fixture();
        var source = new EventBundleImpl();
        source.push(new EventImpl("first", new EventContextImpl(fixture.original, fixture.principal)));
        source.push(new EventImpl("second", new EventContextImpl(fixture.original, fixture.principal)));
        var resolutions = new AtomicInteger();
        var bundle = new ReconnectedEventBundleImpl(source, "listener", () -> {
            resolutions.incrementAndGet();
            return fixture.access;
        });
        try {
            assertThat(bundle).hasSize(2);
            assertThat(bundle.iterator().next().getContext().getCoreSession()).isSameAs(fixture.system);
            assertThat(resolutions.get()).isEqualTo(1);
            verify(fixture.sessions).createCoreSession("repo", new SystemPrincipal("acting-user"));
        } finally {
            bundle.disconnect();
        }
    }

    @Test
    void refetchesThroughTheInjectedSessionFactoryAndRestoresTheCaller() {
        var fixture = new Fixture();
        var refetched = mock(DocumentModel.class);
        when(fixture.system.exists(fixture.ref)).thenReturn(true);
        when(fixture.system.getDocument(fixture.ref)).thenReturn(refetched);
        try (var caller = new LoginContext(fixture.principal)) {
            var bundle = new ReconnectedEventBundleImpl(fixture.bundle, "listener", fixture.access);
            try {
                var context = (DocumentEventContext) bundle.peek().getContext();
                assertThat(context.getCoreSession()).isSameAs(fixture.system);
                assertThat(context.getSourceDocument()).isSameAs(refetched);
                verify(fixture.sessions).createCoreSession("repo", new SystemPrincipal("acting-user"));
                assertThat(LoginContext.getCurrentPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
            } finally {
                bundle.disconnect();
            }
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
        }
    }

    @Test
    void failedSessionReconnectionDoesNotLeakItsSystemScope() {
        var fixture = new Fixture();
        when(fixture.sessions.createCoreSession(eq("repo"), any())).thenThrow(new IllegalStateException("reconnect failed"));
        try (var caller = new LoginContext(fixture.principal)) {
            var bundle = new ReconnectedEventBundleImpl(fixture.bundle, "listener", fixture.access);
            assertThatThrownBy(bundle::peek).hasMessage("reconnect failed");
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller.getPrincipal());
        }
    }

    @Test
    void failedSessionReconnectionPreservesFailureAndClearsLoginWhenCloseFails() {
        var access = mock(CoreSessionAccess.class);
        var login = mock(LoginContext.class);
        var failure = new IllegalStateException("reconnect failed");
        var cleanupFailure = new IllegalStateException("logout failed");
        when(access.loginSystem()).thenReturn(login);
        when(access.getSystemSession("repo", "acting-user")).thenThrow(failure);
        doThrow(cleanupFailure).when(login).close();
        var bundle = new ReconnectedEventBundleImpl(new EventBundleImpl(), "listener", access);

        assertThatThrownBy(() -> bundle.getReconnectedCoreSession("repo", "acting-user"))
                .isSameAs(failure)
                .hasSuppressedException(cleanupFailure);
        assertThat(bundle.loginCtx).isNull();
        assertThat(bundle.reconnectedCoreSession).isNull();
        verify(login).close();
    }

    static class Fixture {
        final RepositoryPrincipal principal = mock(RepositoryPrincipal.class);
        final CoreSession original = mock(CoreSession.class);
        final CoreSession system = mock(CoreSession.class);
        final CoreSessionService sessions = mock(CoreSessionService.class);
        final DocumentModel document = mock(DocumentModel.class);
        final IdRef ref = new IdRef("doc");
        final EventBundleImpl bundle = new EventBundleImpl();
        final CoreSessionAccess access = new CoreSessionAccess(() -> sessions,
                () -> new LoginServiceImpl(name -> principal));

        Fixture() {
            when(principal.getActingId()).thenReturn("acting-user");
            when(original.getRepositoryName()).thenReturn("repo");
            when(system.getRepositoryName()).thenReturn("repo");
            when(system.getPrincipal()).thenReturn(new SystemPrincipal("acting-user"));
            when(document.getRef()).thenReturn(ref);
            when(sessions.createCoreSession(eq("repo"), any())).thenReturn(system);
            bundle.push(new EventImpl("changed", new DocumentEventContext(original, principal, document)));
        }
    }
}
