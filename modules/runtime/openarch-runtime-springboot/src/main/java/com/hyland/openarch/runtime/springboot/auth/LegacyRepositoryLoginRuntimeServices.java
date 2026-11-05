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
package com.hyland.openarch.runtime.springboot.auth;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.runtime.api.login.LoginContext;

/** Compatibility alias; use {@link com.hyland.openarch.web.auth.LegacyRepositoryLoginRuntimeServices}. */
@Deprecated
public final class LegacyRepositoryLoginRuntimeServices {

    private LegacyRepositoryLoginRuntimeServices() {
    }

    public static boolean isInitialized() {
        return com.hyland.openarch.web.auth.LegacyRepositoryLoginRuntimeServices.isInitialized();
    }

    public static LoginContext loginUser(String userId) throws LoginException {
        return com.hyland.openarch.web.auth.LegacyRepositoryLoginRuntimeServices.loginUser(userId);
    }
}
