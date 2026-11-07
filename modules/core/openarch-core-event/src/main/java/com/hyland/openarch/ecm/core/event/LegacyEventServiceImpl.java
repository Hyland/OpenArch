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

import com.hyland.openarch.ecm.core.event.impl.EventListenerList;
import com.hyland.openarch.ecm.core.event.impl.EventListenerRegistry;
import com.hyland.openarch.ecm.core.event.impl.LegacyPostCommitEventExecutor;

/** Provides legacy extension-registry and property behavior to the XML service wrapper. */
public final class LegacyEventServiceImpl extends EventServiceImpl {

    private static final String SHUTDOWN_TIMEOUT_PROPERTY =
            "com.hyland.openarch.ecm.core.event.shutdown.timeoutMillis";

    public LegacyEventServiceImpl() {
        super(new EventListenerList(), new LegacyPostCommitEventExecutor(), DEFAULT_SHUTDOWN_TIMEOUT);
    }

    @Override
    public void init() {
        listenerDescriptors = LegacyEventRuntimeServices
                .<EventListenerRegistry> extensionRegistry(NAME, EVENT_LISTENER_XP).getListeners();
    }

    @Override
    protected long getShutdownTimeoutMillis() {
        String value = LegacyEventRuntimeServices.property(SHUTDOWN_TIMEOUT_PROPERTY);
        return value == null ? DEFAULT_SHUTDOWN_TIMEOUT : Long.parseLong(value);
    }
}
