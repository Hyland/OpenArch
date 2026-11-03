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

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.api.login.LoginService;

/** Injected counterpart of session/security scope helpers; transaction boundaries remain caller-owned. */
public final class CoreSessionAccess {

    private final Supplier<CoreSessionService> sessions;
    private final Supplier<LoginService> logins;

    public CoreSessionAccess(Supplier<CoreSessionService> sessions, Supplier<LoginService> logins) {
        this.sessions = Objects.requireNonNull(sessions);
        this.logins = Objects.requireNonNull(logins);
    }

    public LoginContext loginUserOrSystem(String username) throws LoginException {
        return Objects.requireNonNull(logins.get().loginUserOrSystem(username), "Login context must not be null");
    }

    public LoginContext loginSystem() {
        return Objects.requireNonNull(logins.get().loginSystem(), "System login context must not be null");
    }

    public CoreSession getSession(String repositoryName) {
        RepositoryPrincipal principal = RepositoryPrincipal.getCurrent();
        if (principal == null) {
            throw new RepositoryException("Cannot create a CoreSession outside a security context, login() missing.");
        }
        return sessions.get().createCoreSession(repositoryName, principal);
    }

    public CoreSession getSystemSession(String repositoryName) {
        return getSystemSession(repositoryName, null);
    }

    public CoreSession getSystemSession(String repositoryName, String originatingUserId) {
        return sessions.get().createCoreSession(repositoryName, new SystemPrincipal(originatingUserId));
    }

    public void doPrivileged(String repositoryName, Consumer<CoreSession> operation) {
        doPrivilegedResult(repositoryName, session -> {
            operation.accept(session);
            return null;
        });
    }

    public <T> T doPrivilegedResult(String repositoryName, Function<CoreSession, T> operation) {
        RepositoryPrincipal principal = RepositoryPrincipal.getCurrent();
        String origin = principal == null ? null : principal.getId();
        return doPrivilegedResult(repositoryName, origin, operation);
    }

    public void doPrivileged(CoreSession session, Consumer<CoreSession> operation) {
        doPrivilegedResult(session, privileged -> {
            operation.accept(privileged);
            return null;
        });
    }

    public <T> T doPrivilegedResult(CoreSession session, Function<CoreSession, T> operation) {
        RepositoryPrincipal principal = Objects.requireNonNull(session.getPrincipal());
        if (principal.isAdministrator()) {
            if (RepositoryPrincipal.isCurrentAdministrator()) {
                return operation.apply(session);
            }
            try (var login = Objects.requireNonNull(logins.get().loginSystem(), "System login context must not be null")) {
                return operation.apply(session);
            }
        }
        return doPrivilegedResult(session.getRepositoryName(), principal.getId(), operation);
    }

    private <T> T doPrivilegedResult(String repositoryName, String origin, Function<CoreSession, T> operation) {
        try (var login = Objects.requireNonNull(logins.get().loginSystem(origin), "System login context must not be null")) {
            return operation.apply(sessions.get().createCoreSession(repositoryName, new SystemPrincipal(origin)));
        }
    }
}
