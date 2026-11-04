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
package com.hyland.openarch.rest.download.test;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.rest.download.DownloadAPI.PATH;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.rest.document.test.NativeDocumentAPITest;
import com.hyland.openarch.rest.download.DownloadAPI;
import com.hyland.openarch.rest.download.DownloadManager;
import com.hyland.openarch.rest.download.DownloadStudioFormDataAPI;

import jakarta.ws.rs.core.Response.Status;

@Import({ DownloadAPI.class, DownloadStudioFormDataAPI.class, DownloadManager.class })
public abstract class NativeDownloadAPITest extends NativeDocumentAPITest {

    protected static final Map<String, String> GENERATE_URL_QUERY_PARAMS = Map.of("expiration", "2000");

    protected CoreSession coreSession;

    protected String docId;

    @BeforeEach
    void createDownloadDocument() {
        coreSession = session;
        DocumentModel doc = coreSession.createDocumentModel("/", "doc", "TestDocument");
        doc.setPropertyValue(SYSFILE_BLOB, blob("hello", "hello world!"));
        doc.setPropertyValue("tp_fileList", List.of(blob("foo", "hello multiple world1!"),
                blob("bar", "hello multiple world2!"), Blobs.createBlob("hello multiple world3!".getBytes())));
        doc.setPropertyValue("tp_fileComplexList",
                List.of(Map.of("filenameItem", "bar", "blobItem", blob("complex", "hello complex world!"))));
        doc.create();
        coreSession.save();
        docId = doc.getId();
    }

    @AfterEach
    void cleanupDownloadDocument() {
        if (docId != null) {
            coreSession.removeDocument(new IdRef(docId));
        }
        docId = null;
    }

    private StringBlob blob(String name, String content) {
        var blob = new StringBlob(content);
        blob.setFilename(name);
        return blob;
    }

    protected void setSysFileBlob(String mimeType, String filename, String content) {
        var doc = coreSession.getDocument(new IdRef(docId));
        doc.setPropertyValue(SYSFILE_BLOB, new StringBlob(content, mimeType, "UTF-8", filename));
        coreSession.save();
    }

    protected ResultActions checkResponseStatus(HttpMethod method, Status expected, String document,
            String xpath, Map<String, String> parameters) throws Exception {
        var builder = request(method, PATH + "/url/{docId}/{propertyXPathAndFilename}", document, xpath + "/test.txt")
                .headers(getRepositoryHttpHeaders(REPO_ID)).with(csrf());
        parameters.forEach(builder::queryParam);
        var result = mvc.perform(builder).andExpect(status().is(expected.getStatusCode()));
        if (expected == Status.OK) {
            result.andExpect(jsonPath("$").exists());
        }
        return result;
    }
}
