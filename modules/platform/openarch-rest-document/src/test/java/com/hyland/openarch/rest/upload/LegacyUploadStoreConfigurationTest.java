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
package com.hyland.openarch.rest.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.autoconfiguration.LegacyUploadStoreAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class LegacyUploadStoreConfigurationTest {

    @Test
    void preservesUploadStoreSettingsAndMetadataRoutingWithoutLookingUpTheLegacyBlobOwner() {
        try (var framework = mockStatic(Framework.class)) {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(LegacyUploadStoreAutoConfiguration.class,
                            KeyValueAutoConfiguration.class, TransientStoreAutoConfiguration.class))
                    .withPropertyValues("openarch.runtime.mode=legacy", "nuxeo.upload.handler.store.ttl=7",
                            "nuxeo.upload.handler.store.ttl2=3").run(context -> {
                                assertThat(context).hasNotFailed();
                                var definition = context.getBean("uploadTransientStoreDefinition",
                                        TransientStoreConfiguration.class);
                                assertThat(definition.descriptor().getFirstLevelTTL()).isEqualTo(7);
                                assertThat(definition.descriptor().getSecondLevelTTL()).isEqualTo(3);
                                assertThat(definition.descriptor().getProperties())
                                        .containsEntry("keyValueStore", "uploadTransientKV")
                                        .containsEntry("blobProvider", "uploadTransientBlobProvider");
                                var service = context.getBean(TransientStoreService.class);
                                var store = service.getStore("uploadTransientStore");
                                store.putParameters("entry", Map.of("name", "compatibility"));
                                assertThat(store.getParameter("entry", "name")).isEqualTo("compatibility");
                                assertThat(service.getStore("other").exists("entry")).isFalse();
                                framework.verifyNoInteractions();
                            });
        }
    }
}
