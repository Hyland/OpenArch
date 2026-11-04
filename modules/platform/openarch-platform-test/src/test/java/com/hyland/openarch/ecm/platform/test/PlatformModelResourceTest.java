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
package com.hyland.openarch.ecm.platform.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.CoreContentModelAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.DocumentType;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.config.SchemaAutoConfiguration;

class PlatformModelResourceTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ConfigurationPersistenceAutoConfiguration.class,
                    CoreContentModelAutoConfiguration.class, SchemaAutoConfiguration.class))
            .withBean("localResourceTestModel", ContentModelResource.class,
                    () -> new ContentModelResource("openarch-platform-test:local-resource-test",
                            Objects.requireNonNull(getClass().getResource("/model/local-resource-test-types.json")),
                            false, 0));

    @Test
    void composesModuleLocalModelResourcesInSpring() {
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            DocumentType documentType = context.getBean(TypeService.class).getDefaultSchemaManager()
                    .getDocumentType("MyFolder");
            assertNotNull(documentType);
            assertEquals("MyFolder", documentType.getName());
        });
    }
}
