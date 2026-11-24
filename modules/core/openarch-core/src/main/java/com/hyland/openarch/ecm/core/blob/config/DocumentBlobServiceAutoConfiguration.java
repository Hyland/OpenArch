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
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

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
import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.ecm.core.repository.RepositoryService;

@AutoConfiguration(after = { BlobServiceAutoConfiguration.class, RepositoryManagerAutoConfiguration.class })
@Import(RetentionAccessPolicyAutoConfiguration.class)
public class DocumentBlobServiceAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(DocumentBlobService.class)
    static class DefaultDocumentBlobConfiguration {
        @Bean
        @ConditionalOnMissingBean(BlobDispatcher.class)
        DefaultBlobDispatcher blobDispatcher(BlobService blobs, RepositoryManager repositories,
                RetentionAccessPolicy retention, List<BlobDispatcherRule> rules) {
            var dispatcher = new DefaultBlobDispatcher(blobs, repositories, retention);
            configureDispatcher(dispatcher, rules);
            return dispatcher;
        }

        @Bean
        static DocumentBlobServiceImpl documentBlobService(BlobService blobs, BlobDispatcher dispatcher,
                ObjectProvider<RepositoryService> repositories, RetentionAccessPolicy retention,
                @Value("${hxpr.blob.gc.slot.prefix.length:" + BlobGCOptions.DEFAULT_SLOT_PREFIX_LENGTH
                        + "}") int gcSlotPrefixLength,
                @Value("${hxpr.blob.gc.disk:" + BlobGCOptions.DEFAULT_DISK + "}") boolean gcDisk,
                @Value("${hxpr.blob.gc.disk.max.memory:" + BlobGCOptions.DEFAULT_DISK_MAX_MEMORY + "}") long gcDiskMaxMemory,
                @Value("${hxpr.blob.gc.disk.max.tmp.files:" + BlobGCOptions.DEFAULT_DISK_MAX_TMP_FILES
                        + "}") int gcDiskMaxTmpFiles) {
            var gcOptions = new BlobGCOptions(gcSlotPrefixLength, gcDisk, gcDiskMaxMemory, gcDiskMaxTmpFiles);
            return new DocumentBlobServiceImpl(blobs, dispatcher, repositories::getObject, retention, gcOptions);
        }
    }

    private static void configureDispatcher(DefaultBlobDispatcher dispatcher, List<BlobDispatcherRule> rules) {
        var properties = new LinkedHashMap<String, String>();
        rules.forEach(rule -> {
            var previous = properties.putIfAbsent(rule.condition(), rule.providerId());
            if (previous != null && !previous.equals(rule.providerId())) {
                throw new IllegalArgumentException("Conflicting blob dispatch rule: " + rule.condition());
            }
        });
        if (!properties.isEmpty()) {
            boolean useRepositoryNameAsDefault = rules.stream().allMatch(BlobDispatcherRule::useRepositoryNameAsDefault);
            if (!useRepositoryNameAsDefault) {
                properties.putIfAbsent("default", "default");
            }
            dispatcher.initialize(properties, useRepositoryNameAsDefault);
        }
    }

}
