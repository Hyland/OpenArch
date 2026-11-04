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
package com.hyland.openarch.rest.event.test;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;
import static com.hyland.openarch.rest.download.DownloadAPI.PATH;
import static jakarta.ws.rs.core.Response.Status.OK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.http.HttpMethod.GET;

import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.http.HttpHeaders;

import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.impl.document.DownloadEvent;
import com.hyland.openarch.ecm.core.event.test.CapturingEventListener;
import com.hyland.openarch.rest.document.test.NativeDocumentAPITest;
import com.hyland.openarch.rest.download.DownloadAPI;
import com.hyland.openarch.rest.download.DownloadManager;
import com.hyland.openarch.rest.download.DownloadStudioFormDataAPI;
import com.hyland.openarch.rest.download.test.NativePresignedUrlTestConfiguration;
import com.hyland.openarch.rest.utils.Versions;

@Import({ DownloadAPI.class, DownloadStudioFormDataAPI.class, DownloadManager.class,
        NativePresignedUrlTestConfiguration.class })
@TestPropertySource("classpath:usage-application.properties")
class DownloadPresignedEventTest extends NativeDocumentAPITest {

    @Autowired
    EventService events;

    @Test
    void testUsageEventForGeneratePreSignedUrl() throws Exception {
        var doc = session.createDocumentModel("/", "doc", "TestDocument");
        doc.setPropertyValue(SYSFILE_BLOB, new StringBlob("hello demo!", TEXT_PLAIN, UTF_8, "demo.txt"));
        doc.create();
        session.save();
        String eventName = DownloadEvent.GENERIC_TYPE_KEY_PATTERN
                .formatted(DownloadEvent.EVENT_NAME_PREFIX, DownloadEvent.GENERIC_TYPE_KEY_SUFFIX);
        try (var listener = new CapturingEventListener(events, eventName)) {
            var headers = getBaseHeaders();
            headers.set(HttpHeaders.ACCEPT, Versions.APP_HXCS_OCTET_STREAM_V1);
            checkResponse(OK, GET, headers,
                    PATH + "/url/{id}/{sysFileBlob}/{fileName}?expiration={expiration}",
                    doc.getId(), SYSFILE_BLOB, "demo.txt", 5000);
            assertEquals(1, listener.getCapturedEvents().size());
            var event = listener.getCapturedEvents().getFirst();
            assertEquals(eventName, event.getName());
            String json = (String) event.getContext().getProperty("data");
            assertNotNull(json);
            JSONAssert.assertEquals("""
                    {"length":11,"mimeType":"text/plain","isPresignedUrl":true,"presignedUrl":true}
                    """, json, JSONCompareMode.STRICT);
        }
    }
}
