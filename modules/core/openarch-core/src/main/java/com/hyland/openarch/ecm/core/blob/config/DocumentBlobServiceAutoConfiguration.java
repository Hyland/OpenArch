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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.config.RetentionAccessPolicyAutoConfiguration;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.blob.BlobDispatcher;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.DefaultBlobDispatcher;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.blob.DocumentBlobServiceImpl;
import com.hyland.openarch.ecm.core.repository.RepositoryService;

@AutoConfiguration
@Import(RetentionAccessPolicyAutoConfiguration.class)
public class DocumentBlobServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(DocumentBlobService.class)
    static class DefaultDocumentBlobConfiguration {
        @Bean
        @ConditionalOnMissingBean(BlobDispatcher.class)
        DefaultBlobDispatcher blobDispatcher(BlobService blobs, RepositoryManager repositories,
                RetentionAccessPolicy retention) {
            return new DefaultBlobDispatcher(blobs, repositories, retention);
        }

        @Bean(initMethod = "start", destroyMethod = "stop")
        DocumentBlobServiceImpl documentBlobService(BlobService blobs, BlobDispatcher dispatcher,
                ObjectProvider<RepositoryService> repositories, RetentionAccessPolicy retention) {
            return new DocumentBlobServiceImpl(blobs, dispatcher, repositories::getObject, retention);
        }
    }
}
