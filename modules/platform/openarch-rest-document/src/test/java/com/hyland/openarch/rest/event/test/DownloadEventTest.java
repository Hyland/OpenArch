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
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;
import static com.hyland.openarch.rest.download.DownloadAPI.PATH;
import static com.hyland.openarch.rest.utils.Headers.HXCS_REPOSITORY;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.document.DownloadEvent;
import com.hyland.openarch.ecm.core.event.test.CapturingEventListener;
import com.hyland.openarch.rest.document.test.NativeDocumentAPITest;
import com.hyland.openarch.rest.download.DownloadAPI;
import com.hyland.openarch.rest.download.DownloadManager;
import com.hyland.openarch.rest.download.DownloadStudioFormDataAPI;
import com.hyland.openarch.rest.utils.Versions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;


@Import({ DownloadAPI.class, DownloadStudioFormDataAPI.class, DownloadManager.class })
@TestPropertySource("classpath:usage-application.properties")
class DownloadEventTest extends NativeDocumentAPITest {

    private static final String EVENT_NAME = DownloadEvent.GENERIC_TYPE_KEY_PATTERN.formatted(DownloadEvent.EVENT_NAME_PREFIX, DownloadEvent.GENERIC_TYPE_KEY_SUFFIX);

    @Autowired
    EventService events;

    @Test
    void testUsageEvent() throws Exception {
        // create a document with a blob property
        String fileName = "hello.txt";
        String fileContent = "hello world!";
        DocumentModel doc = session.createDocumentModel("/", "doc", "TestDocument");
        doc.setPropertyValue(SYSFILE_BLOB, new StringBlob(fileContent, TEXT_PLAIN, UTF_8, fileName));
        doc.create();
        session.save();

        // download the blob
        try (CapturingEventListener listener = new CapturingEventListener(events, EVENT_NAME)) {
            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(List.of(MediaType.valueOf(Versions.APP_HXCS_OCTET_STREAM_V1)));
            headers.add(HXCS_REPOSITORY, REPO_ID);

            var result = checkResponse(OK, GET, headers, PATH + "/{id}/{sysFileBlob}/{fileName}", doc.getId(), SYSFILE_BLOB,
                    fileName);
            mvc.perform(asyncDispatch(result.andReturn())).andExpect(status().isOk());

            // verify that the event was captured
            assertEquals(1, listener.getCapturedEvents().size());
            Event event = listener.getCapturedEvents().getFirst();
            assertEquals(EVENT_NAME, event.getName());
            String actualJson = (String) event.getContext().getProperty("data");
            assertNotNull(actualJson);
            String expectedJson = """
                {
                  "length": 12,
                  "mimeType": "text/plain",
                  "isPresignedUrl": false,
                  "presignedUrl": false
                }
                """;
            JSONAssert.assertEquals(expectedJson, actualJson, JSONCompareMode.STRICT);
        }
    }

}
