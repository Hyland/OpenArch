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
package com.hyland.openarch.ecm.core.storage;

import com.hyland.openarch.runtime.api.Framework;

/** Provides delta settings for legacy callers that do not have injected repository services. */
public final class LegacyDeltaConfiguration {

    private static final String DISABLED_DELTA_PROP = "com.hyland.openarch.core.delta.disabled";

    private LegacyDeltaConfiguration() {
    }

    public static boolean isDisabled() {
        return Boolean.parseBoolean(Framework.getProperty(DISABLED_DELTA_PROP, "false"));
    }
}
