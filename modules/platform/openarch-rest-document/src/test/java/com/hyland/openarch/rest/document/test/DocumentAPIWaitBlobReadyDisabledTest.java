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

import static jakarta.ws.rs.core.Response.Status.OK;
import static org.springframework.http.HttpMethod.POST;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadStatus;
import com.hyland.openarch.rest.upload.malware.MalwareScanSettings;

/**
 * Attaching uploads to documents with malware scanning disabled: {@code waitBlobReady} changes nothing.
 */
@TestPropertySource(properties = { MalwareScanSettings.ENABLED_PROPERTY + "=false" })
public class DocumentAPIWaitBlobReadyDisabledTest extends AbstractDocumentAPIWaitBlobReadyTest {

    @Test
    public void testScanningDisabledKeepsLegacyBehavior() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);

        checkResponseWithPayload(OK, POST, REPO_ID, fileJson(upload.getId()), ROOT_PATH + "?waitBlobReady=false");
    }

}
