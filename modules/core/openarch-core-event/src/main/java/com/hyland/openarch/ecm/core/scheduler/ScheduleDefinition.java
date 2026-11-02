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

import java.io.Serializable;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import org.quartz.CronExpression;

/** A native schedule; its job factory may resolve a singleton or a fresh prototype for each firing. */
public record ScheduleDefinition(String id, String cronExpression, ZoneId timeZone, String userId,
        Supplier<? extends ScheduledJob> jobs, Map<String, Serializable> parameters) {

    public ScheduleDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(cronExpression);
        Objects.requireNonNull(jobs);
        if (id.isBlank() || !CronExpression.isValidExpression(cronExpression)) {
            throw new IllegalArgumentException("Invalid schedule id or cron expression: " + id + " (" + cronExpression
                    + ")");
        }
        parameters = Map.copyOf(parameters);
    }

    public ScheduleDefinition(String id, String cronExpression, Supplier<? extends ScheduledJob> jobs) {
        this(id, cronExpression, null, null, jobs, Map.of());
    }
}
