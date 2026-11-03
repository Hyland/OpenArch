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
package com.hyland.openarch.ecm.core;

import java.util.Objects;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.schema.ContentModelResource;

@TestConfiguration(proxyBeanMethods = false)
public class NativeRepositoryValueModelTestConfiguration {

    @Bean
    ContentModelResource repositoryValueTypes() {
        return model("test-repository-value-types.json", false);
    }

    @Bean
    ContentModelResource repositorySchemas() {
        return model("test-repo-core-types-contrib-schemas.json", false);
    }

    @Bean
    ContentModelResource repositorySchemaPatch() {
        return model("test-repo-core-types-contrib-schemas.patch.json", true);
    }

    @Bean
    ContentModelResource repositoryTypes() {
        return model("test-repo-core-types-contrib-types.json", false);
    }

    @Bean
    ContentModelResource repositoryTypePatch() {
        return model("test-repo-core-types-contrib-types.patch.json", true);
    }

    static ContentModelResource model(String name, boolean patch) {
        return new ContentModelResource(name,
                Objects.requireNonNull(NativeRepositoryValueModelTestConfiguration.class.getResource("/model/" + name)),
                patch);
    }
}
