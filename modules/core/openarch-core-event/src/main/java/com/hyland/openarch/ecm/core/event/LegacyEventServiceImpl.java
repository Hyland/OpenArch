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
package com.hyland.openarch.ecm.core.event;

import java.util.Objects;
import java.util.function.Supplier;

import org.springframework.core.env.Environment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.impl.EventListenerList;
import com.hyland.openarch.ecm.core.event.impl.LegacyPostCommitEventExecutor;

/** Preserves compatibility executor settings around a supplied typed listener catalog. */
public final class LegacyEventServiceImpl extends EventServiceImpl {

    private static final String SHUTDOWN_TIMEOUT_PROPERTY =
            "com.hyland.openarch.ecm.core.event.shutdown.timeoutMillis";

    private final Environment environment;

    public LegacyEventServiceImpl(EventListenerList listeners, Environment environment,
            Supplier<CoreSessionAccess> sessions) {
        super(listeners, new LegacyPostCommitEventExecutor(environment, sessions), DEFAULT_SHUTDOWN_TIMEOUT);
        this.environment = Objects.requireNonNull(environment);
    }

    @Override
    protected long getShutdownTimeoutMillis() {
        String value = environment.getProperty(SHUTDOWN_TIMEOUT_PROPERTY);
        return value == null ? DEFAULT_SHUTDOWN_TIMEOUT : Long.parseLong(value);
    }
}
