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

import static com.hyland.openarch.rest.document.AbstractDocumentAPI.PATH;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.blob.malware.MalwareScanTag;
import com.hyland.openarch.rest.document.DocumentAPI;
import com.hyland.openarch.rest.document.DocumentMultipartController;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadStatus;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.malware.MalwareScanTestConfiguration;
import com.hyland.openarch.rest.upload.malware.TestMalwareScanStatusSource;
import com.hyland.openarch.rest.upload.test.UploadStoreTestConfiguration;

/**
 * Attaching uploads to documents while their malware scan is in progress ({@code waitBlobReady}), with a simulated
 * scanner. The malware scan settings are set by each test class.
 */
@Import({ DocumentAPI.class, DocumentMultipartController.class, DocumentAPITestConfiguration.class,
        UploadStoreTestConfiguration.class, MalwareScanTestConfiguration.class })
public abstract class AbstractDocumentAPIWaitBlobReadyTest extends APITest {

    protected static final String ROOT_PATH = PATH + "/" + ROOT_ID;

    protected static final String REJECTED_MESSAGE = "The upload %s was rejected by the malware scan: malware was "
            + "found, or the file could not be scanned.";

    @Autowired
    protected UploadHandler handler;

    @Autowired
    protected TestMalwareScanStatusSource scanner;

    @AfterEach
    public void resetScanner() {
        scanner.setMalwareScanTag(MalwareScanTag.PENDING);
    }

    protected Upload upload(UploadStatus status) {
        Upload upload = handler.newUpload();
        upload.addBlob(Blobs.createBlob("test content", "text/plain", UTF_8.name(), "test.txt"));
        upload.setStatus(status);
        return upload;
    }

    protected Upload upload(UploadStatus status, String filename) {
        Upload upload = handler.newUpload();
        upload.addBlob(Blobs.createBlob("test content", "text/plain", UTF_8.name(), filename));
        upload.setStatus(status);
        return upload;
    }

    protected static String namedFileJson(String name, String uploadId) {
        return """
                {
                  "sys_name": "%s",
                  "sys_primaryType": "SysFile",
                  "sysfile_blob": { "uploadId": "%s" }
                }
                """.formatted(name, uploadId);
    }

    protected static String fileJson(String uploadId) {
        return """
                {
                  "sys_name": "file-%s",
                  "sys_primaryType": "SysFile",
                  "sysfile_blob": { "uploadId": "%s" }
                }
                """.formatted(UUID.randomUUID(), uploadId);
    }

}
