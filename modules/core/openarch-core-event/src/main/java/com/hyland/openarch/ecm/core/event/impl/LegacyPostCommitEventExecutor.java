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
package com.hyland.openarch.ecm.core.event.impl;

import com.hyland.openarch.ecm.core.event.LegacyEventRuntimeServices;

/** Provides Framework-backed timeout settings to the legacy XML event service. */
public final class LegacyPostCommitEventExecutor extends PostCommitEventExecutor {

    private Integer legacyTimeoutMillis;

    public LegacyPostCommitEventExecutor() {
        super(DEFAULT_TIMEOUT_MS, Long.parseLong(DEFAULT_BULK_TIMEOUT_S) * 1000);
    }

    @Override
    protected int getDefaultTimeoutMs() {
        if (legacyTimeoutMillis == null) {
            String configured = LegacyEventRuntimeServices.property(TIMEOUT_MS_PROP);
            if (configured != null) {
                legacyTimeoutMillis = Integer.parseInt(configured);
            } else if (LegacyEventRuntimeServices.isTestModeSet()) {
                legacyTimeoutMillis = DEFAULT_TIMEOUT_TEST_MS;
            } else {
                legacyTimeoutMillis = DEFAULT_TIMEOUT_MS;
            }
        }
        return legacyTimeoutMillis;
    }

    @Override
    protected long getBulkTimeoutMillis() {
        String configured = LegacyEventRuntimeServices.property(BULK_TIMEOUT_PROP, DEFAULT_BULK_TIMEOUT_S);
        return Long.parseLong(configured) * 1000;
    }
}
