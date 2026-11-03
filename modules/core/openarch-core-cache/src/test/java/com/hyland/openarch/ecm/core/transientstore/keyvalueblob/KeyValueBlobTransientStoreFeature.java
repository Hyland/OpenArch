/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.transientstore.keyvalueblob;

import java.nio.file.Path;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobProvider;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

@Configuration(proxyBeanMethods = false)
@Import({ KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class, TransientStoreAutoConfiguration.class })
public class KeyValueBlobTransientStoreFeature {

    @Bean
    BlobStoreServices blobStoreServices(ObjectProvider<BlobService> blobs, KeyValueService keys, Path directory) {
        return new BlobStoreServices(blobs::getObject, (provider, key) -> {
            throw new AssertionError("Unexpected asynchronous digest");
        }, keys, directory);
    }

    @Bean
    BlobProviderConfiguration defaultBlobProvider(BlobStoreServices services, Path directory) {
        return new BlobProviderConfiguration("default", () -> new LocalBlobProvider(services, directory), Map.of());
    }

    @Bean
    BlobProviderConfiguration transientBlobProvider(BlobStoreServices services, Path directory) {
        return new BlobProviderConfiguration("mytransient", () -> new LocalBlobProvider(services, directory),
                Map.of("path", "mytransientbinaries"));
    }

    @Bean
    BlobProviderConfiguration memoryBlobProvider(BlobStoreServices services) {
        return new BlobProviderConfiguration("inmemtransient", () -> new InMemoryBlobProvider(services),
                Map.of("transient", "true"));
    }

    @Bean
    TransientStoreConfiguration defaultStore(KeyValueService keys, BlobService blobs) {
        return new TransientStoreConfiguration(new TransientStoreConfig("default", null, 1, 1, null, null,
                Map.of("defaultBlobProvider", "mytransient")), () -> new KeyValueBlobTransientStore(keys, blobs));
    }

    @Bean
    TransientStoreConfiguration memoryStore() {
        return new TransientStoreConfiguration(new TransientStoreConfig("inmemstore", null, null, null, null, null,
                Map.of("blobProvider", "inmemtransient")));
    }
}
