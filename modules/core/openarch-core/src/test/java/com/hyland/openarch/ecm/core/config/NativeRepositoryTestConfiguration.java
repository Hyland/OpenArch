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

import java.util.Objects;

import javax.security.auth.login.LoginException;

import jakarta.transaction.TransactionManager;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.SessionImpl;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.api.config.CoreSessionAccessAutoConfiguration;
import com.hyland.openarch.ecm.core.api.validation.config.DocumentValidationAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventRaiserAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventSenderAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.EventServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.config.RepositoryServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;
import com.hyland.openarch.ecm.core.security.config.SecurityServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.config.DBSRepositoryServicesAutoConfiguration;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;

/** Reusable native core assembly; a backend and the existing imperative transaction facility are supplied by the test. */
@Configuration(proxyBeanMethods = false)
@Import({ KeyValueAutoConfiguration.class, ConfigurationPersistenceAutoConfiguration.class,
        SchemaAutoConfiguration.class, RepositoryManagerAutoConfiguration.class, ClusterNodeAutoConfiguration.class,
        SecurityServiceAutoConfiguration.class, DocumentEnrichmentAutoConfiguration.class,
        CoreDocumentEnrichersAutoConfiguration.class,
        DocumentValidationAutoConfiguration.class, BlobServiceAutoConfiguration.class,
        DocumentBlobServiceAutoConfiguration.class, EventServiceAutoConfiguration.class,
        DocumentEventSenderAutoConfiguration.class, DocumentEventRaiserAutoConfiguration.class,
        MetricsRegistryAutoConfiguration.class, RepositoryServiceAutoConfiguration.class,
        CoreSessionServiceAutoConfiguration.class, TrashServiceAutoConfiguration.class,
        CoreSessionAccessAutoConfiguration.class,
        DBSRepositoryServicesAutoConfiguration.class })
public class NativeRepositoryTestConfiguration {

    @Bean
    ContentModelResource bootstrapModel() {
        return new ContentModelResource("openarch-core:bootstrap-model",
                Objects.requireNonNull(SessionImpl.class.getResource("/model/bootstrap-model.json")), false, 0);
    }

    @Bean
    PrincipalFactory principalFactory() {
        return name -> {
            throw new LoginException("This repository fixture only enables system logins");
        };
    }

    @Bean
    LoginServiceImpl loginService(PrincipalFactory principals) {
        return new LoginServiceImpl(principals);
    }

    @Bean(destroyMethod = "")
    @ConditionalOnMissingBean(TransactionManager.class)
    TransactionManager existingImperativeTransactionManager() {
        return Objects.requireNonNull(RepositoryContainer.getTransactionManager(),
                "The test must install the existing imperative transaction facility");
    }
}
