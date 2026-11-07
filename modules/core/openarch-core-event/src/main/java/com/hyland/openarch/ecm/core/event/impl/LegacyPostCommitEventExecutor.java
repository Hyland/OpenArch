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

import java.util.Objects;
import java.util.function.Supplier;

import org.springframework.core.env.Environment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;

/** Preserves compatibility timeout resolution using the receiving Spring environment. */
public final class LegacyPostCommitEventExecutor extends PostCommitEventExecutor {

    private final Environment environment;

    private Integer legacyTimeoutMillis;

    public LegacyPostCommitEventExecutor(Environment environment, Supplier<CoreSessionAccess> sessions) {
        super(DEFAULT_TIMEOUT_MS, Long.parseLong(DEFAULT_BULK_TIMEOUT_S) * 1000,
                requireEnvironment(environment, sessions));
        this.environment = environment;
    }

    private static Supplier<CoreSessionAccess> requireEnvironment(Environment environment,
            Supplier<CoreSessionAccess> sessions) {
        Objects.requireNonNull(environment);
        return Objects.requireNonNull(sessions);
    }

    @Override
    protected int getDefaultTimeoutMs() {
        if (legacyTimeoutMillis == null) {
            String configured = environment.getProperty(TIMEOUT_MS_PROP);
            if (configured != null) {
                legacyTimeoutMillis = Integer.parseInt(configured);
            } else if (Boolean.parseBoolean(environment.getProperty("com.hyland.openarch.runtime.testing"))) {
                legacyTimeoutMillis = DEFAULT_TIMEOUT_TEST_MS;
            } else {
                legacyTimeoutMillis = DEFAULT_TIMEOUT_MS;
            }
        }
        return legacyTimeoutMillis;
    }

    @Override
    protected long getBulkTimeoutMillis() {
        String configured = environment.getProperty(BULK_TIMEOUT_PROP, DEFAULT_BULK_TIMEOUT_S);
        return Long.parseLong(configured) * 1000;
    }
}
