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
package com.hyland.openarch.ecm.core.scheduler;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.cluster.ClusterService;

/** Provides Framework dependencies and utilities for legacy scheduler construction and execution. */
public final class LegacySchedulerRuntimeServices {

    private LegacySchedulerRuntimeServices() {
    }

    public static SchedulerService scheduler() {
        return Framework.getService(SchedulerService.class);
    }

    public static ClusterService cluster() {
        return Framework.getService(ClusterService.class);
    }

    public static LoginContext loginUserOrSystem(String userId) throws LoginException {
        return Framework.loginUserOrSystem(userId);
    }

    public static boolean isTestModeSet() {
        return Framework.isTestModeSet();
    }

    public static String expandVars(String value) {
        return Framework.expandVars(value);
    }

    public static String property(String name) {
        return Framework.getProperty(name);
    }
}
