/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.event.test;

import static jakarta.ws.rs.core.Response.Status.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;
import static com.hyland.openarch.rest.document.AbstractDocumentAPI.PATH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.document.UploadEvent;
import com.hyland.openarch.ecm.core.event.test.CapturingEventListener;
import com.hyland.openarch.rest.document.DocumentAPI;
import com.hyland.openarch.rest.document.test.NativeAPITest;
import com.hyland.openarch.rest.document.test.DocumentAPITestConfiguration;
import com.hyland.openarch.rest.query.test.NativeQueryDocumentModelConfiguration;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.test.NativeUploadTestConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;


@Import({ DocumentAPITestConfiguration.class, DocumentAPI.class, NativeQueryDocumentModelConfiguration.class,
        NativeUploadTestConfiguration.class })
@TestPropertySource("classpath:usage-application.properties")
class UploadEventTest extends NativeAPITest {

    private static final String EVENT_NAME = UploadEvent.GENERIC_TYPE_KEY_PATTERN.formatted(UploadEvent.EVENT_NAME_PREFIX, UploadEvent.GENERIC_TYPE_KEY_SUFFIX);

    @Autowired
    UploadHandler handler;

    @Autowired
    EventService events;

    @Test
    void testUsageEvent() throws Exception {
        try (CapturingEventListener listener = new CapturingEventListener(events, EVENT_NAME)) {
            // create a new upload and add a blob to it
            Upload upload = handler.newUpload();
            String content = "test content";
            upload.addBlob(Blobs.createBlob(content, TEXT_PLAIN, UTF_8, "test.txt"));

            // create a document referencing the upload
            String creationJson = """
                {
                  "sys_title": "My File",
                  "sysfile_blob": {
                    "uploadId": "%s"
                  },
                  "sys_primaryType": "TestDocument"
                }
                """.formatted(upload.getId());
            checkResponseWithPayload(OK, POST, APPLICATION_JSON_VALUE, REPO_ID, creationJson, PATH + "/{id}", ROOT_ID);

            // verify that the event was captured
            assertEquals(1, listener.getCapturedEvents().size());
            Event event = listener.getCapturedEvents().getFirst();
            assertEquals(EVENT_NAME, event.getName());

            // Validate UploadEvent metadata
            String actualJson = (String) event.getContext().getProperty("data");
            assertNotNull(actualJson);
            String expectedJson = """
                {
                  "mimeType": "%s",
                  "length": %d,
                  "isPresignedUrl": false,
                  "presignedUrl": false
                }
                """.formatted(TEXT_PLAIN, content.length());
            JSONAssert.assertEquals(expectedJson, actualJson, JSONCompareMode.STRICT);
        }
    }

}
