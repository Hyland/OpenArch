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
package com.hyland.openarch.rest.exception;

import java.io.Serial;
import java.time.Duration;

import com.hyland.openarch.common.RetryAfterHint;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import jakarta.ws.rs.core.Response;

/**
 * Thrown when a request attaches an upload whose blob is not ready yet (malware scan in progress) and the client asked
 * not to wait for it ({@code waitBlobReady=false}): 202, the client polls the upload at the given location, then sends
 * the request again.
 * <p>
 * Not a 503: the proxies in front of the repository would retry the request on another node, and the client would get a
 * 504 instead.
 * <p>
 * Not an error, and common: a client that attaches an upload right after storing it gets it until the scan ends. So
 * no stack trace is collected, which is the costly part of creating an exception.
 */
public final class UploadNotReadyException extends RepositoryException implements RetryAfterHint {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String uploadId;

    private final String uploadStatus;

    private final String location;

    private final int retryAfterSeconds;

    /**
     * @param uploadId     the upload not ready yet
     * @param uploadStatus the current status of the upload
     * @param location     where the client polls the upload
     * @param retryAfter   the delay advertised to the client before polling
     */
    public UploadNotReadyException(String uploadId, String uploadStatus, String location, Duration retryAfter) {
        super("Upload not ready yet, malware scan in progress: " + uploadId, Response.Status.ACCEPTED.getStatusCode());
        this.uploadId = uploadId;
        this.uploadStatus = uploadStatus;
        this.location = location;
        this.retryAfterSeconds = (int) Math.max(1, Math.ceilDiv(retryAfter.toMillis(), 1000));
    }

    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }

    public String getUploadId() {
        return uploadId;
    }

    public String getUploadStatus() {
        return uploadStatus;
    }

    public String getLocation() {
        return location;
    }

    @Override
    public int getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

}
