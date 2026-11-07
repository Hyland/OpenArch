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

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;

@Import(DocumentDTORecordWriteTest.RecordStorage.class)
class DocumentDTORecordWriteTest extends SpringDocumentDTOWriteTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class RecordStorage {
        @Bean
        BlobProviderConfiguration recordsProvider(
                @Qualifier("defaultBlobProvider") BlobProviderConfiguration defaultProvider) {
            return new BlobProviderConfiguration("records", defaultProvider.factory(),
                    Map.of("record", "true", "path", "records"));
        }

        @Bean
        BlobDispatcherRule recordDispatch() {
            return new BlobDispatcherRule("records", "records");
        }

        @Bean
        BlobDispatcherRule defaultRecordDispatch() {
            return new BlobDispatcherRule("default", "default");
        }
    }

    @Test
    void testGovernable() throws Exception {
        doTestWrite(MY_GOVERNABLE_FILE, false, doc -> {
            session.setRecord(doc.getRef(), true);
            session.setRetainUntil(doc.getRef(), Instant.now().plusSeconds(2));
            return doc;
        }, """
                {
                  "sys_id": "{DOCID}",
                  "sys_parentId": "{PARENTID}",
                  "sys_ancestorIds": ["{ANCESTORIDS}"],
                  "sys_changeToken": "1-0",
                  "sys_gen": 1,
                  "sys_ugen": 0,
                  "sys_mixinTypes": ["SysFilish", "SysGovernable"],
                  "sys_acl": [
                    {"granted":true,"permission":"Read","status":"EFFECTIVE","user":{"id":"bobId"}}
                  ],
                  "sys_effectiveAcl": [
                    {"granted":true,"permission":"Read","status":"EFFECTIVE","user":{"id":"bobId"}},
                    {"granted":true,"permission":"ReadVersion","status":"EFFECTIVE","user":{"id":"aliceId"}}
                  ],
                  "sys_effectivePermissions": [
                    "CreateChild","CreateVersion","DeleteChild","ManageLock","ManageRetention",
                    "ManageSecurity","Read","ReadVersion","WriteVersion"
                  ],
                  "sys_name": "file",
                  "sys_parentPath": "/foo/bar",
                  "sys_path": "/foo/bar/file",
                  "sys_primaryType": "MyGovernableFile",
                  "sys_racl": ["u:bobId"],
                  "sys_repository": "test",
                  "sys_lifecycleState": "draft",
                  "sys_lockCreated": "2021-10-24T00:00:00.000Z",
                  "sys_lockOwner": {
                    "email":"test.user@example.com","firstName":"Test",
                    "id":"ff7b0360-3594-416c-b587-2fa4dd0839ce","lastName":"User",
                    "properties":{"YOJ":"2013","empId":"E443336-3675","favouriteColor":"beige"}
                  },
                  "sys_isFolderish": false,
                  "sysgov_hasLegalHold": false,
                  "sysgov_isRecord": true,
                  "sysgov_retainUntil": "2021-10-24T00:00:02.000Z",
                  "sys_pathDepth": 4,
                  "sys_contributors": [{
                    "email":"test.user@example.com","firstName":"Test",
                    "id":"ff7b0360-3594-416c-b587-2fa4dd0839ce","lastName":"User",
                    "properties":{"YOJ":"2013","empId":"E443336-3675","favouriteColor":"beige"}
                  }],
                  "sys_created": "2021-10-24T00:00:00.000Z",
                  "sys_creator": {
                    "email":"test.user@example.com","firstName":"Test",
                    "id":"ff7b0360-3594-416c-b587-2fa4dd0839ce","lastName":"User",
                    "properties":{"YOJ":"2013","empId":"E443336-3675","favouriteColor":"beige"}
                  },
                  "sys_description": "My description",
                  "sys_lastContributor": {
                    "email":"test.user@example.com","firstName":"Test",
                    "id":"ff7b0360-3594-416c-b587-2fa4dd0839ce","lastName":"User",
                    "properties":{"YOJ":"2013","empId":"E443336-3675","favouriteColor":"beige"}
                  },
                  "sys_modified": "2021-10-24T00:00:00.000Z",
                  "sys_title": "Some file",
                  "sysfile_blob": {
                    "key":"records:{DOCID}","filename":"hello.txt","mimeType":"text/plain","encoding":"UTF-8",
                    "digest":"2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824","length":5
                  }
                }
                """);
    }
}
