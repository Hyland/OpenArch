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

import java.security.Principal;
import java.util.Objects;
import java.util.function.Supplier;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.ecm.platform.usermanager.RepositoryPrincipalImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.api.login.LoginContext;

/** Preserves deferred compatibility user-manager acquisition and its standalone fallback. */
public final class LegacyUserManagerPrincipalFactory implements PrincipalFactory {

    private final Supplier<UserManager> userManagers;

    private final Supplier<LoginContext> systemLogin;

    public LegacyUserManagerPrincipalFactory(Supplier<UserManager> userManagers, Supplier<LoginContext> systemLogin) {
        this.userManagers = Objects.requireNonNull(userManagers);
        this.systemLogin = Objects.requireNonNull(systemLogin);
    }

    @Override
    public Principal createPrincipal(String username) throws LoginException {
        var manager = userManagers.get();
        if (manager == null) {
            return new RepositoryPrincipalImpl(username);
        }
        return new UserManagerPrincipalFactory(manager, systemLogin).createPrincipal(username);
    }
}
