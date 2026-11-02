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
package com.hyland.openarch.ecm.core.security;

import java.util.Objects;
import java.util.function.Supplier;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;

/** Context-owned dependencies shared by dynamically constructed repository policies. */
public record SecurityPolicyServices(SecurityService security, TypeService types, ConfigurationService configurations,
        Supplier<TaskService> tasks, RetentionAccessPolicy retention) {

    public SecurityPolicyServices {
        Objects.requireNonNull(security);
        Objects.requireNonNull(types);
        Objects.requireNonNull(configurations);
        Objects.requireNonNull(tasks);
        Objects.requireNonNull(retention);
    }

    public SecurityPolicyServices(SecurityService security, TypeService types, ConfigurationService configurations,
            Supplier<TaskService> tasks) {
        this(security, types, configurations, tasks, RetentionAccessPolicy.DEFAULT);
    }
}
