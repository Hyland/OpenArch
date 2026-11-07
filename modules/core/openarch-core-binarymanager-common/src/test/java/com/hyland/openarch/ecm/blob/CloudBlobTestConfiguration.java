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
package com.hyland.openarch.ecm.blob;

import java.util.Objects;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;

/** Explicit Spring model and dispatcher contributions shared by cloud-provider document tests. */
@Configuration(proxyBeanMethods = false)
public class CloudBlobTestConfiguration {

    @Bean
    ContentModelResource cloudBlobSchemas() {
        return model("test-cloud-doctype-schemas.json");
    }

    @Bean
    ContentModelResource cloudBlobTypes() {
        return model("test-cloud-doctype-types.json");
    }

    @Bean
    BlobDispatcherRule cloudTestBlobProvider() {
        return new BlobDispatcherRule("blob_xpath=cloud-test_blob", "test");
    }

    @Bean
    BlobDispatcherRule cloudOtherBlobProvider() {
        return new BlobDispatcherRule("blob_xpath=cloud-other_blob", "other");
    }

    @Bean
    ContentModelResource cloudRecordTypes() {
        return model("test-cloud-record-doctype-types.json");
    }

    @Bean
    BlobDispatcherRule cloudRecordDefaultProvider() {
        return new BlobDispatcherRule("default", "integration");
    }

    private ContentModelResource model(String name) {
        return new ContentModelResource("integration-cloud-blob:" + name,
                Objects.requireNonNull(getClass().getResource("/model/" + name)), false);
    }
}
