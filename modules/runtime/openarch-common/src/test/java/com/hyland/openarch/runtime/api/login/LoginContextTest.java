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

class LoginContextTest {

    @AfterEach
    void clearPrincipalStack() {
        LoginContext.clearPrincipalStack();
    }

    @Test
    void nestedContextsRestoreThePreviousPrincipal() {
        Principal caller = () -> "caller";
        Principal system = () -> "system";

        try (var callerContext = new LoginContext(caller)) {
            try (var systemContext = new LoginContext(system)) {
                assertThat(LoginContext.getCurrentPrincipal()).isSameAs(system);
                assertThat(LoginContext.getPrincipalStack()).containsExactly(caller, system);
            }
            assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller);
        }

        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }

    @Test
    void closingAContextMoreThanOnceDoesNotPopAnotherPrincipal() {
        Principal caller = () -> "caller";
        Principal system = () -> "system";
        var callerContext = new LoginContext(caller);
        var systemContext = new LoginContext(system);

        systemContext.close();
        systemContext.close();

        assertThat(LoginContext.getCurrentPrincipal()).isSameAs(caller);
        callerContext.close();
        assertThat(LoginContext.getCurrentPrincipal()).isNull();
    }
}
