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
import static com.hyland.openarch.rest.document.test.ContentTestHelper.getJsonPath;
import static jakarta.ws.rs.core.HttpHeaders.CONTENT_TYPE;
import static jakarta.ws.rs.core.HttpHeaders.LOCATION;
import static jakarta.ws.rs.core.HttpHeaders.RETRY_AFTER;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON_PATCH_JSON;
import static jakarta.ws.rs.core.Response.Status.ACCEPTED;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static jakarta.ws.rs.core.Response.Status.OK;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.blob.malware.MalwareScanTag;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadStatus;
import com.hyland.openarch.rest.upload.malware.MalwareScanSettings;
import com.hyland.openarch.rest.upload.malware.UploadMalwareRejectedException;

/**
 * Attaching uploads to documents while their malware scan is in progress ({@code waitBlobReady}).
 */
@TestPropertySource(properties = { MalwareScanSettings.ENABLED_PROPERTY + "=true" })
public class DocumentAPIWaitBlobReadyTest extends AbstractDocumentAPIWaitBlobReadyTest {

    @Test
    public void testReadyUploadIsAttached() throws Exception {
        Upload upload = upload(UploadStatus.READY);

        checkResponseWithPayload(OK, POST, REPO_ID, fileJson(upload.getId()), ROOT_PATH + "?waitBlobReady=false");
    }

    @Test
    public void testUploadInScanIsAcceptedWithoutWait() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);

        checkResponseWithPayload(ACCEPTED, POST, REPO_ID, fileJson(upload.getId()),
                ROOT_PATH + "?waitBlobReady=false").andExpectAll(header().string(RETRY_AFTER, "5"),
                        header().string(LOCATION, "/api/upload/" + upload.getId()),
                        jsonPath("uploadId").value(upload.getId()), jsonPath("status").value("PROCESSING"));
    }

    @Test
    public void testAcceptedCreateWritesNothingAndTheRequestSucceedsOnceScanned() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);
        String payload = namedFileJson("accepted-then-created", upload.getId());

        checkResponseWithPayload(ACCEPTED, POST, REPO_ID, payload, ROOT_PATH + "?waitBlobReady=false");
        upload.setStatus(UploadStatus.READY);

        // a document created by the 202 would make this a duplicate name (409)
        var created = checkResponseWithPayload(OK, POST, REPO_ID, payload, ROOT_PATH + "?waitBlobReady=false");
        assertEquals("accepted-then-created", getJsonPath(created, "sys_name"));
        assertEquals("test.txt", getJsonPath(created, "sysfile_blob.filename"));
    }

    @Test
    public void testAcceptedUpdateLeavesTheDocumentUntouchedAndSucceedsOnceScanned() throws Exception {
        var created = checkResponseWithPayload(OK, POST, REPO_ID,
                fileJson(upload(UploadStatus.READY, "old.txt").getId()), ROOT_PATH);
        String docPath = PATH + "/" + getJsonPath(created, "sys_id");
        Upload upload = upload(UploadStatus.PROCESSING, "new.txt");
        String body = """
                { "sysfile_blob": { "uploadId": "%s" } }
                """.formatted(upload.getId());

        checkResponseWithPayload(ACCEPTED, PUT, REPO_ID, body, docPath + "?waitBlobReady=false");

        var unchanged = checkResponse(OK, GET, REPO_ID, docPath);
        assertEquals("old.txt", getJsonPath(unchanged, "sysfile_blob.filename"));
        upload.setStatus(UploadStatus.READY);
        var updated = checkResponseWithPayload(OK, PUT, REPO_ID, body, docPath + "?waitBlobReady=false");
        assertEquals("new.txt", getJsonPath(updated, "sysfile_blob.filename"));
    }

    @Test
    public void testAcceptedPatchLeavesTheDocumentUntouchedAndSucceedsOnceScanned() throws Exception {
        var created = checkResponseWithPayload(OK, POST, REPO_ID,
                fileJson(upload(UploadStatus.READY, "old.txt").getId()), ROOT_PATH);
        String docPath = PATH + "/" + getJsonPath(created, "sys_id");
        Upload upload = upload(UploadStatus.PROCESSING, "new.txt");
        String patch = """
                [ { "op": "replace", "path": "/sysfile_blob", "value": { "uploadId": "%s" } } ]
                """.formatted(upload.getId());

        checkResponseWithPayload(ACCEPTED, PATCH, APPLICATION_JSON_PATCH_JSON, REPO_ID, patch,
                docPath + "?waitBlobReady=false").andExpect(header().string(RETRY_AFTER, "5"));

        assertEquals("old.txt", getJsonPath(checkResponse(OK, GET, REPO_ID, docPath), "sysfile_blob.filename"));
        upload.setStatus(UploadStatus.READY);
        var patched = checkResponseWithPayload(OK, PATCH, APPLICATION_JSON_PATCH_JSON, REPO_ID, patch,
                docPath + "?waitBlobReady=false");
        assertEquals("new.txt", getJsonPath(patched, "sysfile_blob.filename"));
    }

    @Test
    public void testAcceptedByPath() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);
        String location = "/api/upload/" + upload.getId();

        // create under a parent path
        checkResponseWithPayload(ACCEPTED, POST, REPO_ID, fileJson(upload.getId()),
                PATH + "/path/?waitBlobReady=false").andExpectAll(header().string(LOCATION, location),
                        header().string(RETRY_AFTER, "5"));
        // upsert at a path
        checkResponseWithPayload(ACCEPTED, PUT, REPO_ID, fileJson(upload.getId()),
                PATH + "/path/by-path-file?upsert=true&waitBlobReady=false").andExpectAll(
                        header().string(LOCATION, location), header().string(RETRY_AFTER, "5"));
        // the upsert creates the document once the upload is ready, then updates it
        upload.setStatus(UploadStatus.READY);
        checkResponseWithPayload(CREATED, PUT, REPO_ID, fileJson(upload.getId()),
                PATH + "/path/by-path-file?upsert=true&waitBlobReady=false");
        Upload other = upload(UploadStatus.PROCESSING);
        String body = """
                { "sysfile_blob": { "uploadId": "%s" } }
                """.formatted(other.getId());
        checkResponseWithPayload(ACCEPTED, PUT, REPO_ID, body, PATH + "/path/by-path-file?waitBlobReady=false")
                .andExpect(header().string(LOCATION, "/api/upload/" + other.getId()));
        checkResponseWithPayload(ACCEPTED, PATCH, APPLICATION_JSON_PATCH_JSON, REPO_ID, """
                [ { "op": "replace", "path": "/sysfile_blob", "value": { "uploadId": "%s" } } ]
                """.formatted(other.getId()), PATH + "/path/by-path-file?waitBlobReady=false");
    }

    @Test
    public void testAcceptedBodyIsNotAnErrorEnvelope() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);

        checkResponseWithPayload(ACCEPTED, POST, REPO_ID, fileJson(upload.getId()),
                ROOT_PATH + "?waitBlobReady=false").andExpectAll(
                        header().string(CONTENT_TYPE, containsString("json")),
                        jsonPath("uploadId").value(upload.getId()), jsonPath("status").value("PROCESSING"),
                        jsonPath("errors").doesNotExist(), jsonPath("message").doesNotExist());
    }

    @Test
    public void testRejectedUploadIsNotAcceptedWithoutWait() throws Exception {
        Upload upload = upload(UploadStatus.ERROR_MALWARE);

        checkResponseWithPayload(UNPROCESSABLE_ENTITY, POST, REPO_ID, fileJson(upload.getId()),
                ROOT_PATH + "?waitBlobReady=false").andExpectAll(
                        jsonPath("errors[0].messageKey").value(UploadMalwareRejectedException.MESSAGE_KEY),
                        header().doesNotExist(LOCATION));
    }

    @Test
    public void testRequestWaitsForScanResult() throws Exception {
        Upload upload = upload(UploadStatus.PROCESSING);
        CompletableFuture<Void> scan = CompletableFuture.runAsync(() -> upload.setStatus(UploadStatus.READY),
                CompletableFuture.delayedExecutor(500, TimeUnit.MILLISECONDS));

        var result = checkResponseWithPayload(OK, POST, REPO_ID, fileJson(upload.getId()), ROOT_PATH);

        scan.join();
        assertEquals("test.txt", getJsonPath(result, "sysfile_blob.filename"));
    }

    @Test
    public void testUploadRejectedByScanIsNotAttached() throws Exception {
        Upload upload = upload(UploadStatus.ERROR_MALWARE);

        checkResponseWithPayload(UNPROCESSABLE_ENTITY, POST, REPO_ID, fileJson(upload.getId()), ROOT_PATH).andExpectAll(
                jsonPath("errors[0].messageKey").value(UploadMalwareRejectedException.MESSAGE_KEY),
                jsonPath("errors[0].message").value(REJECTED_MESSAGE.formatted(upload.getId())));
    }

    @Test
    public void testUpdateAndPatchAreAcceptedWithoutWait() throws Exception {
        var created = checkResponseWithPayload(OK, POST, REPO_ID, fileJson(upload(UploadStatus.READY).getId()),
                ROOT_PATH);
        String docPath = PATH + "/" + getJsonPath(created, "sys_id");
        String uploadId = upload(UploadStatus.PROCESSING).getId();

        checkResponseWithPayload(ACCEPTED, PUT, REPO_ID, """
                { "sysfile_blob": { "uploadId": "%s" } }
                """.formatted(uploadId), docPath + "?waitBlobReady=false").andExpect(
                        header().string(LOCATION, "/api/upload/" + uploadId));
        checkResponseWithPayload(ACCEPTED, PATCH, APPLICATION_JSON_PATCH_JSON, REPO_ID, """
                [ { "op": "replace", "path": "/sysfile_blob", "value": { "uploadId": "%s" } } ]
                """.formatted(uploadId), docPath + "?waitBlobReady=false");
    }

    @Test
    public void testMultipartUpdateIsAttachedOnceScanned() throws Exception {
        var created = checkResponseWithPayload(OK, POST, REPO_ID, fileJson(upload(UploadStatus.READY).getId()),
                ROOT_PATH);
        String docPath = PATH + "/" + getJsonPath(created, "sys_id");
        MockMultipartFile file = new MockMultipartFile("newUploadId", "updated.txt", MediaType.TEXT_PLAIN_VALUE,
                "updated content".getBytes(UTF_8));
        CompletableFuture<Void> scan = CompletableFuture.runAsync(() -> scanner.setMalwareScanTag(MalwareScanTag.OK),
                CompletableFuture.delayedExecutor(500, TimeUnit.MILLISECONDS));

        var result = checkResponseWithPayloadForMultipartFormData(OK, PUT, REPO_ID, """
                { "sysfile_blob": { "uploadId": "newUploadId" } }
                """, docPath, new MockMultipartFile[] { file });

        scan.join();
        assertEquals("updated.txt", getJsonPath(result, "sysfile_blob.filename"));
    }

    @Test
    public void testMultipartUploadIsAttachedOnceScanned() throws Exception {
        MockMultipartFile file = new MockMultipartFile("mainUploadId", "test.txt", MediaType.TEXT_PLAIN_VALUE,
                "test content".getBytes(UTF_8));
        CompletableFuture<Void> scan = CompletableFuture.runAsync(() -> scanner.setMalwareScanTag(MalwareScanTag.OK),
                CompletableFuture.delayedExecutor(500, TimeUnit.MILLISECONDS));

        var result = checkResponseWithPayloadForMultipartFormData(OK, POST, REPO_ID, fileJson("mainUploadId"),
                ROOT_PATH, new MockMultipartFile[] { file });

        scan.join();
        assertEquals("test.txt", getJsonPath(result, "sysfile_blob.filename"));
    }

    @Test
    public void testMultipartUploadWithMalwareIsRejected() throws Exception {
        scanner.setMalwareScanTag(MalwareScanTag.MALWARE);
        MockMultipartFile file = new MockMultipartFile("mainUploadId", "test.txt", MediaType.TEXT_PLAIN_VALUE,
                "test content".getBytes(UTF_8));

        checkResponseWithPayloadForMultipartFormData(UNPROCESSABLE_ENTITY, POST, REPO_ID, fileJson("mainUploadId"),
                ROOT_PATH, new MockMultipartFile[] { file }).andExpect(
                        jsonPath("errors[0].messageKey").value(UploadMalwareRejectedException.MESSAGE_KEY));
    }

}
