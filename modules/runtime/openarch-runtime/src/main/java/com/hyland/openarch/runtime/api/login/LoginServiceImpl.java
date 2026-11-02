/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.runtime.api.login;

import java.security.Principal;
import java.util.Objects;

import javax.security.auth.login.LoginException;

public class LoginServiceImpl implements LoginService {

    private PrincipalFactory principalFactory;

    public LoginServiceImpl() {
    }

    public LoginServiceImpl(PrincipalFactory principalFactory) {
        this.principalFactory = Objects.requireNonNull(principalFactory);
    }

    void setPrincipalFactory(PrincipalFactory principalFactory) {
        this.principalFactory = principalFactory;
    }

    @Override
    public LoginContext loginUser(String userId) throws LoginException {
        return loginPrincipal(principalFactory.createPrincipal(userId));
    }

    @Override
    public LoginContext loginUserOrSystem(String userId) throws LoginException {
        return userId == null || SYSTEM_USERNAME.equals(userId) ? loginSystem() : loginUser(userId);
    }

    @Override
    public LoginContext loginSystem() {
        return loginSystem(null);
    }

    @Override
    public LoginContext loginSystem(String userId) {
        return loginPrincipal(new SystemID(userId));
    }

    @Override
    public LoginContext loginPrincipal(Principal principal) {
        return new LoginContext(principal);
    }

    public static class SystemID implements Principal {

        private final String userId;

        public SystemID(String origId) {
            userId = origId == null ? SYSTEM_USERNAME : origId;
        }

        @Override
        public String getName() {
            return userId;
        }

        @Override
        public boolean equals(Object object) {
            if (object instanceof SystemID other) {
                return Objects.equals(userId, other.userId);
            }
            return false;
        }

        @Override
        public int hashCode() {
            return userId == null ? 0 : userId.hashCode();
        }

    }

}
