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
package com.hyland.openarch.rest.query.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.schema.ContentModelResource;

@TestConfiguration(proxyBeanMethods = false)
public class NativeQueryDocumentModelConfiguration {

    @Bean
    ContentModelResource restQuerySchemas() {
        return model("test-rest-model-schemas.json", false, 400);
    }

    @Bean
    ContentModelResource restQueryDublinCore() {
        return model("test-mydublincore.patch.json", true, 500);
    }

    @Bean
    ContentModelResource restQuerySchemaPatch() {
        return model("test-rest-model-schemas.patch.json", true, 600);
    }

    @Bean
    ContentModelResource restQueryTypes() {
        return model("test-rest-model-types.json", false, 700);
    }

    @Bean
    ContentModelResource restQueryTypePatch() {
        return model("test-rest-model-types.patch.json", true, 800);
    }

    private static ContentModelResource model(String name, boolean patch, int order) {
        return new ContentModelResource("rest-query:" + name,
                NativeQueryDocumentModelConfiguration.class.getResource("/model/" + name), patch, order);
    }
}
