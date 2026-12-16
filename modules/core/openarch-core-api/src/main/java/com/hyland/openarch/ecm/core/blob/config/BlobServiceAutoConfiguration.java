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

import java.time.Clock;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobServiceImpl;
import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

/** Spring blob-service ownership with module-contributed provider definitions. */
@AutoConfiguration(after = KeyValueAutoConfiguration.class)
@EnableConfigurationProperties(BlobDeletionProperties.class)
public class BlobServiceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(BlobGCOptions.class)
    public BlobGCOptions blobGCOptions(
            @Value("${hxpr.blob.gc.slot.prefix.length:" + BlobGCOptions.DEFAULT_SLOT_PREFIX_LENGTH + "}") int prefixLength,
            @Value("${hxpr.blob.gc.disk:" + BlobGCOptions.DEFAULT_DISK + "}") boolean disk,
            @Value("${hxpr.blob.gc.disk.max.memory:" + BlobGCOptions.DEFAULT_DISK_MAX_MEMORY + "}") long maxMemory,
            @Value("${hxpr.blob.gc.disk.max.tmp.files:" + BlobGCOptions.DEFAULT_DISK_MAX_TMP_FILES + "}") int maxTmpFiles,
            @Value("${hxpr.blob.gc.timeout.seconds:" + BlobGCOptions.DEFAULT_TIMEOUT_SECONDS + "}") int timeoutSeconds) {
        return new BlobGCOptions(prefixLength, disk, maxMemory, maxTmpFiles, timeoutSeconds);
    }

    @Bean
    @ConditionalOnMissingBean(BlobService.class)
    public BlobServiceImpl blobService(List<BlobProviderConfiguration> configurations,
            KeyValueService keyValueService, BlobDeletionProperties properties, BlobGCOptions gcOptions) {
        return new BlobServiceImpl(configurations, keyValueService, properties.getDelay(), Clock.systemUTC(), gcOptions);
    }

}
