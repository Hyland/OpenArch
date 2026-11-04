/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/) and others.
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
package com.hyland.openarch.ecm.platform.usermanager;

import java.util.function.Supplier;

import com.hyland.openarch.runtime.api.Framework;

/** Provides runtime-backed services for legacy user-manager callers. */
public final class LegacyUserManagerRuntimeServices {

    private LegacyUserManagerRuntimeServices() {
    }

    public static UserManager getUserManager() {
        return Framework.getService(UserManager.class);
    }

    public static <T> T doPrivileged(Supplier<T> operation) {
        return Framework.doPrivileged(operation);
    }
}
