/*
 * (C) Copyright 2021-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.upload.handler;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import com.hyland.openarch.rest.upload.config.UploadCleanupAutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import com.hyland.openarch.autoconfiguration.NativeUploadStoreAutoConfiguration;

import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.common.RuntimeMode;

/**
 * Configuration for {@link UploadHandler} bean injection.
 */
@Configuration
@Import(UploadCleanupAutoConfiguration.class)
@ImportAutoConfiguration(NativeUploadStoreAutoConfiguration.class)
public class UploadHandlerConfig {

    private static final Logger log = LogManager.getLogger(UploadHandlerConfig.class);

    public static final String TRANSIENT_STORE_NAME = "uploadTransientStore";

    public UploadHandlerConfig() {
        log.debug("UploadHandlerConfig is being loaded");
    }

    @Bean
    @ConditionalOnMissingBean(UploadHandler.class)
    public UploadHandler handler(ObjectProvider<TransientStoreService> stores,
            @Value("${nuxeo.tmp.dir:${java.io.tmpdir}}") Path temporaryDirectory,
            Environment environment) throws IOException {
        var service = stores.getIfAvailable();
        if (service != null) {
            return new DefaultUploadHandler(service, temporaryDirectory);
        }
        if (!RuntimeMode.isLegacy(environment.getProperty("openarch.runtime.mode"))) {
            throw new IllegalStateException("TransientStoreService bean is required in native mode");
        }
        return new DefaultUploadHandler(stores::getObject, temporaryDirectory);
    }

}
