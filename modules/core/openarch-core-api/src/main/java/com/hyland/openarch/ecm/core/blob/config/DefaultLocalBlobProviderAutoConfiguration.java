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

import java.nio.file.Path;
import java.util.Map;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;

/** Explicit native equivalent of blobprovider-config.xml; alternate backends supply a typed default provider bean. */
@AutoConfiguration(before = BlobServiceAutoConfiguration.class)
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
@EnableConfigurationProperties(DefaultLocalBlobProviderAutoConfiguration.LocalBlobProperties.class)
public class DefaultLocalBlobProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "defaultBlobProvider")
    BlobProviderConfiguration defaultBlobProvider(BlobStoreServices stores, LocalBlobProperties properties) {
        String implementation = properties.core().binarymanager();
        if (!LocalBlobProvider.class.getName().equals(implementation)) {
            throw new IllegalArgumentException("Native default blob provider does not support " + implementation
                    + "; supply a defaultBlobProvider BlobProviderConfiguration bean for this backend");
        }
        return new BlobProviderConfiguration("default", () -> new LocalBlobProvider(stores, properties.data().dir()),
                Map.of("path", properties.binarystores().root().resolve("binaries").toString(),
                        "key", properties.core().binarymanagerKey()));
    }

    @ConfigurationProperties("nuxeo")
    public record LocalBlobProperties(@DefaultValue Binarystores binarystores, @DefaultValue Data data,
            @DefaultValue Core core) {

        public record Binarystores(@DefaultValue("/tmp") Path root) {
        }

        public record Data(@DefaultValue("nxserver/data") Path dir) {
        }

        public record Core(
                @DefaultValue("com.hyland.openarch.ecm.core.blob.LocalBlobProvider") String binarymanager,
                @DefaultValue("") String binarymanagerKey) {
        }
    }
}
