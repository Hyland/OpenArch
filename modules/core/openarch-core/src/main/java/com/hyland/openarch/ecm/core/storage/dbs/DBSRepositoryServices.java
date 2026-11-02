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
package com.hyland.openarch.ecm.core.storage.dbs;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import io.dropwizard.metrics5.MetricRegistry;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.api.validation.DocumentValidationService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.async.tasks.message.DocumentTask;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiserService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventSenderService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.pubsub.PubSubService;

/** Explicit context affinity for storage objects constructed outside the Spring singleton lifecycle. */
public record DBSRepositoryServices(TypeService types, SecurityService security, DocumentBlobService blobs,
        DocumentEnrichmentService enrichment, DocumentValidationService validation, RepositoryManager repositories,
        ClusterService cluster, EventService events, Supplier<TaskService> taskService,
        Supplier<CoreSessionService> coreSessions, Supplier<DocumentEventRaiserService> eventRaisers,
        Supplier<DocumentEventSenderService> documentEvents, Supplier<PubSubService> pubSub, MetricRegistry metrics,
        boolean deltasDisabled, long queryLogMinDurationNanos, RetentionAccessPolicy retention, TaskBuffer bufferedTasks) {

    public DBSRepositoryServices {
        Objects.requireNonNull(types);
        Objects.requireNonNull(security);
        Objects.requireNonNull(blobs);
        Objects.requireNonNull(enrichment);
        Objects.requireNonNull(validation);
        Objects.requireNonNull(repositories);
        Objects.requireNonNull(cluster);
        Objects.requireNonNull(events);
        Objects.requireNonNull(taskService);
        Objects.requireNonNull(coreSessions);
        Objects.requireNonNull(eventRaisers);
        Objects.requireNonNull(documentEvents);
        Objects.requireNonNull(pubSub);
        Objects.requireNonNull(metrics);
        Objects.requireNonNull(retention);
        Objects.requireNonNull(bufferedTasks);
    }

    /** Keeps after-commit batching shared across repositories in one context, but not across contexts. */
    public static class TaskBuffer {
        final ThreadLocal<List<DocumentTask>> tasks = new ThreadLocal<>();
    }
}
