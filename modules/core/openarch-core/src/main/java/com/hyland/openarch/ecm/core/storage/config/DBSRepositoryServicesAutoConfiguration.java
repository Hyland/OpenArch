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
package com.hyland.openarch.ecm.core.storage.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import io.dropwizard.metrics5.MetricRegistry;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.config.RetentionAccessPolicyAutoConfiguration;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.validation.DocumentValidationService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiserService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventSenderService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.cluster.ClusterService;
import com.hyland.openarch.runtime.pubsub.PubSubService;

@AutoConfiguration
@Import(RetentionAccessPolicyAutoConfiguration.class)
@EnableConfigurationProperties(DBSQueryProperties.class)
public class DBSRepositoryServicesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(DBSRepositoryServices.class)
    public DBSRepositoryServices dbsRepositoryServices(TypeService types, SecurityService security,
            DocumentBlobService blobs, DocumentEnrichmentService enrichment, DocumentValidationService validation,
            RepositoryManager repositories, ClusterService cluster, EventService events, ObjectProvider<TaskService> tasks,
            ObjectProvider<CoreSessionService> sessions, ObjectProvider<DocumentEventRaiserService> raisers,
            ObjectProvider<DocumentEventSenderService> documentEvents, ObjectProvider<PubSubService> pubSub,
            MetricRegistry metrics, DBSQueryProperties query, RetentionAccessPolicy retention,
            @Value("${com.hyland.openarch.core.delta.disabled:false}") boolean deltasDisabled) {
        return new DBSRepositoryServices(types, security, blobs, enrichment, validation, repositories, cluster, events,
                tasks::getObject, sessions::getObject, raisers::getObject, documentEvents::getObject, pubSub::getObject,
                metrics, deltasDisabled, query.logMinDurationNanos(), retention, new DBSRepositoryServices.TaskBuffer());
    }
}
