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
package com.hyland.openarch.common;

import java.util.Locale;

/** Supported application modes while legacy runtime compatibility is being retired. */
public enum RuntimeMode {
    NATIVE,
    LEGACY;

    public static RuntimeMode parse(String value) {
        if (value == null) {
            return NATIVE;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "native" -> NATIVE;
            case "legacy" -> LEGACY;
            default -> throw new IllegalStateException("openarch.runtime.mode must be 'native' or 'legacy'");
        };
    }

    public static boolean isLegacy(String value) {
        return parse(value) == LEGACY;
    }
}
