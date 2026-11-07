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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.async.tasks.ComputeDigestTask;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LegacyBlobRuntimeServices;
import com.hyland.openarch.runtime.kv.KeyValueService;

@AutoConfiguration
public class BlobStoreServicesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
    public BlobStoreServices blobStoreServices(ObjectProvider<BlobService> blobs, ObjectProvider<TaskService> tasks,
            KeyValueService keyValues, @Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path temporaryDirectory)
            throws IOException {
        Files.createDirectories(temporaryDirectory);
        return new BlobStoreServices(blobs::getObject,
                (provider, key) -> tasks.getObject().submitTask(new ComputeDigestTask(provider, key)),
                keyValues, temporaryDirectory);
    }

    @Bean
    @ConditionalOnMissingBean(BlobStoreServices.class)
    @ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
    BlobStoreServices legacyBlobStoreServices(ObjectProvider<BlobService> blobs, KeyValueService keyValues,
            @Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path temporaryDirectory) throws IOException {
        Files.createDirectories(temporaryDirectory);
        return new BlobStoreServices(blobs::getObject, LegacyBlobRuntimeServices::requestDigest, keyValues,
                temporaryDirectory);
    }
}
