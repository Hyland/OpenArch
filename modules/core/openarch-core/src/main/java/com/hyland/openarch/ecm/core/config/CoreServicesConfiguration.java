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
package com.hyland.openarch.ecm.core.config;

import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.api.config.CoreSessionAccessAutoConfiguration;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.api.validation.config.DocumentValidationAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventRaiserAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventSenderAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.config.RepositoryServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;
import com.hyland.openarch.ecm.core.security.config.SecurityServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.config.DBSRepositoryServicesAutoConfiguration;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsServiceAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

/** Explicit application/test core bundle; callers supply repository/blob definitions and their login service. */
@Configuration(proxyBeanMethods = false)
@ImportAutoConfiguration({ ImperativeTransactionAutoConfiguration.class, KeyValueAutoConfiguration.class,
        TaskServiceAutoConfiguration.class, PubSubAutoConfiguration.class,
        ConfigurationPersistenceAutoConfiguration.class, CoreContentModelAutoConfiguration.class,
        SchemaAutoConfiguration.class, RepositoryManagerAutoConfiguration.class, ClusterNodeAutoConfiguration.class,
        SecurityServiceAutoConfiguration.class, DocumentEnrichmentAutoConfiguration.class,
        CoreDocumentEnrichersAutoConfiguration.class, DocumentValidationAutoConfiguration.class,
        BlobServiceAutoConfiguration.class, BlobStoreServicesAutoConfiguration.class, DocumentBlobServiceAutoConfiguration.class,
        EventServiceAutoConfiguration.class, DocumentEventSenderAutoConfiguration.class,
        DocumentEventRaiserAutoConfiguration.class, MetricsRegistryAutoConfiguration.class,
        RepositoryServiceAutoConfiguration.class, CoreSessionServiceAutoConfiguration.class,
        TrashServiceAutoConfiguration.class, CoreSessionAccessAutoConfiguration.class,
        DBSRepositoryServicesAutoConfiguration.class, MetricsServiceAutoConfiguration.class })
public class CoreServicesConfiguration {
}
