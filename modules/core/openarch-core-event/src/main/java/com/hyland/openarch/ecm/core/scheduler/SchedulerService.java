/*
 * (C) Copyright 2007-2026 Hyland (https://www.hyland.com/).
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

import java.time.Duration;

/**
 * Scheduler service.
 */
public interface SchedulerService {

    String CLUSTER_START_DURATION_PROP = "org.nuxeo.scheduler.cluster.start.duration";

    Duration CLUSTER_START_DURATION_DEFAULT = Duration.ofMinutes(1);

    /**
     * Checks if the owning application scheduler has started.
     * <p>
     * Used to delay job execution until scheduler startup has completed.
     *
     * @return {@code true} if the owning scheduler has started
     * @since 5.6
     */
    boolean hasApplicationStarted();

}
