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
package com.hyland.openarch.rest.audit;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;
import static com.hyland.openarch.rest.download.DownloadAPI.PATH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.api.event.CoreEventConstants;
import com.hyland.openarch.ecm.core.api.event.DocumentEventTypes;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.test.CapturingEventListener;
import com.hyland.openarch.rest.document.test.DocumentAPITest;
import com.hyland.openarch.rest.download.DownloadAPI;
import com.hyland.openarch.rest.download.DownloadManager;
import com.hyland.openarch.rest.download.DownloadStudioFormDataAPI;
import com.hyland.openarch.rest.download.test.PresignedUrlTestConfiguration;
import com.hyland.openarch.rest.utils.Versions;

@Import({ DownloadAPI.class, DownloadStudioFormDataAPI.class, DownloadManager.class,
        PresignedUrlTestConfiguration.class })
@TestPropertySource(properties = "hxp.audit.events.nucleus.enabled=true")
class DownloadPresignedAuditEventTest extends DocumentAPITest {

    @Autowired
    EventService events;

    @Test
    void testPreSignedUrlFlagForDownLoadEvent() throws Exception {
        var doc = session.createDocumentModel("/", "doc", "TestDocument");
        doc.setPropertyValue(SYSFILE_BLOB, new StringBlob("hello Test!", TEXT_PLAIN, UTF_8, "test.txt"));
        doc.create();
        session.save();
        try (var listener = new CapturingEventListener(events, DocumentEventTypes.DOCUMENT_DOWNLOADED)) {
            mvc.perform(get(String.join("/", PATH, "url", doc.getId(), SYSFILE_BLOB, "test.txt"))
                    .accept(Versions.APP_HXCS_OCTET_STREAM_V1).headers(getRepositoryHttpHeaders(REPO_ID))
                    .queryParam("expiration", "5000")).andExpect(status().isOk());
            assertEquals(1, listener.getCapturedEvents().size());
            var event = listener.getCapturedEvents().getFirst();
            assertEquals(DocumentEventTypes.DOCUMENT_DOWNLOADED, event.getName());
            assertTrue((Boolean) event.getContext().getProperty(CoreEventConstants.IS_PRESIGNED_URL));
        }
    }
}
