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
package com.hyland.openarch.autoconfiguration;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.keyvalueblob.KeyValueBlobTransientStore;
import com.hyland.openarch.ecm.core.blob.BlobService;
import org.springframework.beans.factory.ObjectProvider;
import com.hyland.openarch.rest.upload.config.UploadStoreProperties;
import com.hyland.openarch.runtime.kv.KeyValueService;

/** Typed compatibility upload store; blob-provider registration remains on the legacy blob owner. */
@AutoConfiguration(before = TransientStoreAutoConfiguration.class)
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
@EnableConfigurationProperties(UploadStoreProperties.class)
public class LegacyUploadStoreAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "uploadTransientStoreDefinition")
    TransientStoreConfiguration uploadTransientStoreDefinition(UploadStoreProperties properties,
            KeyValueService keyValues, ObjectProvider<BlobService> blobs) {
        return new TransientStoreConfiguration(NativeUploadStoreAutoConfiguration.descriptor(properties),
                () -> new KeyValueBlobTransientStore(() -> keyValues, blobs::getObject));
    }
}
