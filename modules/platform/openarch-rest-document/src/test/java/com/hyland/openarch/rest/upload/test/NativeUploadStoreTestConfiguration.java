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
package com.hyland.openarch.rest.upload.test;

import java.nio.file.Path;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.hyland.openarch.ecm.core.transientstore.SimpleTransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.rest.upload.config.UploadStoreProperties;
import com.hyland.openarch.autoconfiguration.NativeUploadStoreAutoConfiguration;

@TestConfiguration(proxyBeanMethods = false)
@ImportAutoConfiguration({ TransientStoreAutoConfiguration.class, NativeUploadStoreAutoConfiguration.class })
@EnableConfigurationProperties(UploadStoreProperties.class)
public class NativeUploadStoreTestConfiguration {

    @Bean("uploadTransientStoreDefinition")
    TransientStoreConfiguration nativeUploadStore(@Value("${nuxeo.tmp.dir}") Path directory,
            UploadStoreProperties properties) {
        return new TransientStoreConfiguration(NativeUploadStoreAutoConfiguration.descriptor(properties),
                () -> new SimpleTransientStore(directory.resolve("transient")));
    }
}
