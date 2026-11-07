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
package com.hyland.openarch.ecm.core.storage.mongodb.config;

import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration.LocalBlobProperties;

/** Retains the legacy provider contribution's gate; repository storage uses the separate nuxeo.dbs flag. */
@AutoConfiguration(after = DefaultLocalBlobProviderAutoConfiguration.class)
@ConditionalOnProperty(name = "nuxeo.vcs.fulltext.storedInBlob", havingValue = "true")
@EnableConfigurationProperties(LocalBlobProperties.class)
public class FulltextBlobProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "fulltextBlobProvider")
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    BlobProviderConfiguration fulltextBlobProvider(
            @Qualifier("defaultBlobProvider") BlobProviderConfiguration defaultProvider, LocalBlobProperties properties) {
        return new BlobProviderConfiguration("fulltext", defaultProvider.factory(),
                Map.of("path", properties.binarystores().root().resolve("fulltext").toString(),
                        "key", properties.core().binarymanagerKey()));
    }

    @Bean
    @Order(100)
    @ConditionalOnMissingBean(name = "fulltextBlobDispatchRule")
    BlobDispatcherRule fulltextBlobDispatchRule() {
        return new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "fulltext");
    }
}
