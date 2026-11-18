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

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.keyvalueblob.KeyValueBlobTransientStore;
import com.hyland.openarch.rest.upload.config.UploadStoreProperties;
import com.hyland.openarch.rest.upload.handler.UploadHandlerConfig;
import com.hyland.openarch.runtime.kv.KeyValueService;

@AutoConfiguration(before = { BlobServiceAutoConfiguration.class, TransientStoreAutoConfiguration.class })
@EnableConfigurationProperties(UploadStoreProperties.class)
public class UploadStoreAutoConfiguration {

    public static final String BLOB_PROVIDER_NAME = "uploadTransientBlobProvider";

    public static final String KEY_VALUE_STORE_NAME = "uploadTransientKV";

    // Do not inherit repository-specific record, key, or namespace settings, or arbitrary provider properties.
    // Upload-specific path, transient, keyStrategy, and bucket.prefix are set explicitly below.
    private static final List<String> INHERITED_STORAGE_PROPERTIES = List.of(
            "bucket", "roleArn", "pathstyleaccess",
            "account.name", "account.key", "container", "endpoint", "createContainer");

    @Bean
    @ConditionalOnMissingBean(name = "uploadTransientStoreDefinition")
    TransientStoreConfiguration uploadTransientStoreDefinition(UploadStoreProperties properties,
            KeyValueService keyValues, BlobService blobs) {
        return new TransientStoreConfiguration(descriptor(properties),
                () -> new KeyValueBlobTransientStore(keyValues, blobs));
    }

    @Bean
    @ConditionalOnMissingBean(name = BLOB_PROVIDER_NAME)
    BlobProviderConfiguration uploadTransientBlobProvider(
            @Qualifier("defaultBlobProvider") BlobProviderConfiguration defaultProvider,
            @Value("${nuxeo.binarystores.root:/tmp}") Path directory) {
        var properties = new HashMap<String, String>();
        for (String name : INHERITED_STORAGE_PROPERTIES) {
            String value = defaultProvider.properties().get(name);
            if (value != null) {
                properties.put(name, value);
            }
        }
        properties.putAll(Map.of("path", directory.resolve("binaries/uploadTransient").toString(),
                "transient", "true", "keyStrategy", "managed", "bucket.prefix", "uploadTransient/"));
        return new BlobProviderConfiguration(BLOB_PROVIDER_NAME, defaultProvider.factory(), properties);
    }

    public static TransientStoreConfig descriptor(UploadStoreProperties properties) {
        return new TransientStoreConfig(UploadHandlerConfig.TRANSIENT_STORE_NAME, null, null, -1,
                properties.ttl(), properties.ttl2(),
                Map.of("keyValueStore", KEY_VALUE_STORE_NAME, "blobProvider", BLOB_PROVIDER_NAME));
    }
}
