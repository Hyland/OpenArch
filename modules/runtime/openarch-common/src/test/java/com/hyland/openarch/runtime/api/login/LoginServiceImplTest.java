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
package com.hyland.openarch.runtime.api.login;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.Principal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LoginServiceImplTest {

    @AfterEach
    void clearPrincipalStack() {
        LoginContext.clearPrincipalStack();
    }

    @Test
    void createsScopedUserAndSystemLogins() throws Exception {
        Principal user = () -> "user";
        var service = new LoginServiceImpl(userId -> user);

        try (var userLogin = service.loginUser("user")) {
            assertThat(userLogin.getPrincipal()).isSameAs(user);
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(user);
        }

        try (var systemLogin = service.loginSystem("origin")) {
            assertThat(systemLogin.getPrincipal()).isEqualTo(new LoginServiceImpl.SystemID("origin"));
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(systemLogin.getPrincipal());
        }
    }

    @Test
    void treatsNullAndSystemIdsAsSystemLogins() throws Exception {
        var service = new LoginServiceImpl(userId -> () -> userId);

        try (var nullLogin = service.loginUserOrSystem(null);
                var systemLogin = service.loginUserOrSystem(LoginService.SYSTEM_USERNAME)) {
            assertThat(nullLogin.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
            assertThat(systemLogin.getPrincipal()).isInstanceOf(LoginServiceImpl.SystemID.class);
        }

        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }
}
