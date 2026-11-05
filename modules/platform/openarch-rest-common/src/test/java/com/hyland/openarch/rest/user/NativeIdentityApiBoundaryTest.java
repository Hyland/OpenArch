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
package com.hyland.openarch.rest.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.platform.usermanager.UserManager;
import com.hyland.openarch.runtime.api.Framework;

class NativeIdentityApiBoundaryTest {

    @Test
    void nativeUserAndGroupApisRequireContextOwnedUserManager() {
        var users = new StaticListableBeanFactory().getBeanProvider(UserManager.class);
        var environment = new MockEnvironment().withProperty("openarch.runtime.mode", "native");
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new UserAPI(users, environment).getUserById("user"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("UserManager bean is required in native mode");
            assertThatThrownBy(() -> new GroupAPI(users, environment).getGroupById("group"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("UserManager bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void runtimeModeParsingIsCaseInsensitiveAndRejectsUnsupportedValues() {
        var users = new StaticListableBeanFactory().getBeanProvider(UserManager.class);
        try (var legacy = mockStatic(Framework.class)) {
            var uppercaseNative = new MockEnvironment().withProperty("openarch.runtime.mode", "NATIVE");
            assertThatThrownBy(() -> new UserAPI(users, uppercaseNative).getUserById("user"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("UserManager bean is required in native mode");

            var unsupported = new MockEnvironment().withProperty("openarch.runtime.mode", "hybrid");
            assertThatThrownBy(() -> new GroupAPI(users, unsupported).getGroupById("group"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("openarch.runtime.mode must be 'native' or 'legacy'");
            legacy.verifyNoInteractions();
        }
    }
}
