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

import static jakarta.ws.rs.core.HttpHeaders.LOCATION;
import static jakarta.ws.rs.core.HttpHeaders.RETRY_AFTER;
import static jakarta.ws.rs.core.Response.Status.SERVICE_UNAVAILABLE;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadStatus;
import com.hyland.openarch.rest.upload.malware.MalwareScanSettings;

/**
 * Attaching uploads to documents whose malware scan does not end within a short max wait.
 */
@TestPropertySource(properties = { MalwareScanSettings.ENABLED_PROPERTY + "=true",
        MalwareScanSettings.WAIT_MAX_PROPERTY + "=1s" })
public class DocumentAPIWaitBlobReadyTimeoutTest extends AbstractDocumentAPIWaitBlobReadyTest {

    @Test
    public void testExplicitWaitBlobReadyTrueFailsServiceUnavailableWhenTheScanTakesTooLong() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);

        checkResponseWithPayload(SERVICE_UNAVAILABLE, POST, REPO_ID, fileJson(upload.getId()),
                ROOT_PATH + "?waitBlobReady=true").andExpectAll(header().string(RETRY_AFTER, "5"),
                        header().doesNotExist(LOCATION));
    }

    @Test
    public void testRequestFailsWhenScanTakesTooLong() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);

        checkResponseWithPayload(SERVICE_UNAVAILABLE, POST, REPO_ID, fileJson(upload.getId()), ROOT_PATH).andExpectAll(
                header().string(RETRY_AFTER, "5"), jsonPath("$.message").value(
                        "Upload not scanned for malware within 1000 ms, retry later: " + upload.getId()));
    }

    @Test
    public void testMultipartUploadAlwaysWaits() throws Exception {
        MockMultipartFile file = new MockMultipartFile("mainUploadId", "test.txt", MediaType.TEXT_PLAIN_VALUE,
                "test content".getBytes(UTF_8));

        // waitBlobReady=false is ignored: the client could not retry without uploading the parts again
        checkResponseWithPayloadForMultipartFormData(SERVICE_UNAVAILABLE, POST, REPO_ID, fileJson("mainUploadId"),
                ROOT_PATH + "?waitBlobReady=false", new MockMultipartFile[] { file }).andExpect(
                        header().string(RETRY_AFTER, "5"));
    }

}
