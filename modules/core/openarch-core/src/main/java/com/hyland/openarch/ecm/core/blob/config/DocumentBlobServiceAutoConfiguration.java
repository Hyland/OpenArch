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
package com.hyland.openarch.ecm.core.blob.config;

import java.util.LinkedHashMap;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Lazy;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.blob.LegacyDocumentBlobRuntimeServices;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.api.config.RetentionAccessPolicyAutoConfiguration;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.blob.BlobDispatcher;
import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.DefaultBlobDispatcher;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobServiceImpl;
import com.hyland.openarch.ecm.core.repository.RepositoryService;

@AutoConfiguration(after = { BlobServiceAutoConfiguration.class, RepositoryManagerAutoConfiguration.class })
@Import(RetentionAccessPolicyAutoConfiguration.class)
public class DocumentBlobServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(DocumentBlobService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    static class DefaultDocumentBlobConfiguration {
        @Bean
        @ConditionalOnMissingBean(BlobDispatcher.class)
        DefaultBlobDispatcher blobDispatcher(BlobService blobs, RepositoryManager repositories,
                RetentionAccessPolicy retention, ObjectProvider<BlobDispatcherRule> rules) {
            var dispatcher = new DefaultBlobDispatcher(blobs, repositories, retention);
            configureDispatcher(dispatcher, rules);
            return dispatcher;
        }

        @Bean(initMethod = "start", destroyMethod = "stop")
        DocumentBlobServiceImpl documentBlobService(BlobService blobs, BlobDispatcher dispatcher,
                ObjectProvider<RepositoryService> repositories, RetentionAccessPolicy retention) {
            return new DocumentBlobServiceImpl(blobs, dispatcher, repositories::getObject, retention);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(DocumentBlobService.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    static class CompatibilityDocumentBlobConfiguration {

        @Bean
        @ConditionalOnMissingBean(BlobDispatcher.class)
        DefaultBlobDispatcher legacyBlobDispatcher(RepositoryManager repositories, RetentionAccessPolicy retention,
                ObjectProvider<BlobDispatcherRule> rules) {
            var dispatcher = new DefaultBlobDispatcher(LegacyDocumentBlobRuntimeServices::blobs, repositories, retention);
            configureDispatcher(dispatcher, rules);
            return dispatcher;
        }

        @Bean(initMethod = "start", destroyMethod = "stop")
        @Lazy
        DocumentBlobServiceImpl legacyDocumentBlobService(BlobDispatcher dispatcher,
                ObjectProvider<RepositoryService> repositories, RetentionAccessPolicy retention) {
            return new DocumentBlobServiceImpl(LegacyDocumentBlobRuntimeServices::blobs, dispatcher,
                    repositories::getObject, retention);
        }
    }

    private static void configureDispatcher(DefaultBlobDispatcher dispatcher, ObjectProvider<BlobDispatcherRule> rules) {
        var properties = new LinkedHashMap<String, String>();
        rules.orderedStream().forEach(rule -> {
            var previous = properties.putIfAbsent(rule.condition(), rule.providerId());
            if (previous != null && !previous.equals(rule.providerId())) {
                throw new IllegalArgumentException("Conflicting blob dispatch rule: " + rule.condition());
            }
        });
        if (!properties.isEmpty()) {
            properties.putIfAbsent("default", "default");
            dispatcher.initialize(properties);
        }
    }

    @Bean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    LegacyServiceBinding<DocumentBlobService> legacyDocumentBlobServiceBinding(ObjectProvider<DocumentBlobService> service) {
        return new LegacyServiceBinding<>(DocumentBlobService.class, service::getObject);
    }

    @Bean
    @Order(-150)
    @ConditionalOnBean(name = "legacyDocumentBlobService")
    ApplicationRunner legacyDocumentBlobStartup(ObjectProvider<DocumentBlobService> service) {
        return arguments -> service.getObject();
    }
}
