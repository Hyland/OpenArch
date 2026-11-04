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
package com.hyland.openarch.rest.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;
import static com.hyland.openarch.rest.download.DownloadAPI.PATH;
import static com.hyland.openarch.rest.download.DownloadManager.CTX_BLOB_FILENAME;
import static com.hyland.openarch.rest.download.DownloadManager.CTX_BLOB_XPATH;
import static com.hyland.openarch.rest.download.DownloadManager.CTX_DOWNLOAD_REASON;
import static com.hyland.openarch.rest.download.DownloadManager.CTX_EXTENDED_INFOS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.Serializable;
import java.util.Map;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.event.DocumentEventTypes;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.event.Event;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.test.CapturingEventListener;
import com.hyland.openarch.rest.document.test.NativeDocumentAPITest;
import com.hyland.openarch.rest.download.DownloadAPI;
import com.hyland.openarch.rest.download.DownloadManager;
import com.hyland.openarch.rest.download.DownloadStudioFormDataAPI;
import com.hyland.openarch.rest.utils.Versions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

@Import({ DownloadStudioFormDataAPI.class, DownloadAPI.class, DownloadManager.class })
@TestPropertySource("classpath:audit-application.properties")
class DownloadAuditEventTest extends NativeDocumentAPITest {

    @Autowired
    EventService events;

    @Test
    void testDocumentDownloadedEvent() throws Exception {
        // create a document with a blob property
        String fileName = "hello.txt";
        String fileContent = "hello world!";
        DocumentModel doc = session.createDocumentModel("/", "doc", "TestDocument");
        doc.setPropertyValue(SYSFILE_BLOB, new StringBlob(fileContent, TEXT_PLAIN, UTF_8, fileName));
        doc.create();
        session.save();

        // download the blob
        try (CapturingEventListener listener = new CapturingEventListener(events, DocumentEventTypes.DOCUMENT_DOWNLOADED)) {
            MvcResult asyncResult = mvc.perform(get(String.join("/", PATH, doc.getId(), SYSFILE_BLOB, fileName))
                                    .accept(Versions.APP_HXCS_OCTET_STREAM_V1)
                                    .headers(getRepositoryHttpHeaders(REPO_ID)))
                                    .andExpect(request().asyncStarted())
                                    .andReturn();

            mvc.perform(asyncDispatch(asyncResult)).andExpect(status().isOk());

            // verify that the event was captured
            assertEquals(1, listener.getCapturedEvents().size());
            Event event = listener.getCapturedEvents().get(0);
            assertEquals(DocumentEventTypes.DOCUMENT_DOWNLOADED, event.getName());
            var extendedInfos = (Map<String, Serializable>) event.getContext().getProperty(CTX_EXTENDED_INFOS);
            assertEquals("hello.txt", extendedInfos.get(CTX_BLOB_FILENAME));
            assertEquals("sysfile_blob", extendedInfos.get(CTX_BLOB_XPATH));
            assertEquals("download", extendedInfos.get(CTX_DOWNLOAD_REASON));
        }
    }

}
