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
package com.hyland.openarch.rest.document.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.rest.acl.ACEMapper;
import com.hyland.openarch.rest.acl.ACLMapper;
import com.hyland.openarch.rest.document.DocumentAPI;
import com.hyland.openarch.rest.document.DocumentManager;
import com.hyland.openarch.rest.document.DocumentMapper;
import com.hyland.openarch.rest.document.utils.ACLChangesHandler;
import com.hyland.openarch.rest.query.test.QueryDocumentModelConfiguration;
import com.hyland.openarch.rest.upload.UploadHandlerCleaner;
import com.hyland.openarch.rest.upload.UploadService;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;
import com.hyland.openarch.rest.upload.malware.UploadReadinessWaiter;

@Import({ DocumentAPI.class, DocumentManager.class, DocumentMapper.class, ACLMapper.class, ACEMapper.class,
        ACLChangesHandler.class, UploadHandlerCleaner.class, QueryDocumentModelConfiguration.class,
        DocumentAPITest.VersionableModel.class })
@MockitoBean(types = { UploadService.class, UploadHandler.class, UploadReadinessWaiter.class,
        UploadMalwareScanGate.class })
public abstract class DocumentAPITest extends APITest {

    @TestConfiguration(proxyBeanMethods = false)
    static class VersionableModel {
        @Bean
        ContentModelResource documentApiWriteSchemas() {
            return new ContentModelResource("document-api-write-schemas",
                    getClass().getResource("/model/test-write-types-contrib-schemas.json"), false, 900);
        }

        @Bean
        ContentModelResource documentApiWriteTypes() {
            return new ContentModelResource("document-api-write-types",
                    getClass().getResource("/model/test-write-types-contrib-types.json"), false, 1000);
        }
    }
}
