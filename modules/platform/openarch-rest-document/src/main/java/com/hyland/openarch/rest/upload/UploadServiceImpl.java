/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.upload;

import static com.hyland.openarch.logging.LogMarkers.BYPASS_CONDENSING;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.NOT_FOUND;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.apache.commons.lang3.StringUtils.isBlank;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.codec.binary.Base64InputStream;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.StopWatch;
import org.apache.http.HeaderElement;
import org.apache.http.NameValuePair;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.conn.DnsResolver;
import org.apache.http.impl.client.CloseableHttpClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.apache.http.message.BasicHeaderValueParser;
import com.hyland.openarch.ecm.core.api.impl.blob.FileBlob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.rest.blob.ContentTypes;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.rest.upload.malware.UploadMalwareScanGate;
import com.hyland.openarch.runtime.httpclient.HttpClientBuilderFactory;

public class UploadServiceImpl implements UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadServiceImpl.class);

    protected static final String DEFAULT_FILE_NAME = "file.bin";

    private static final String CONTENT_TYPE_URI_LIST = "text/uri-list";

    private static final String BODY_ENCODING_BASE64 = "base64";

    private final Environment environment;

    private final UploadMalwareScanGate malwareScanGate;

    private boolean started;

    private CloseableHttpClient httpClient;

    private final Function<String, String> properties;

    // only used for testing
    public static volatile CyclicBarrier _testProcessingStatusBarrier;

    private final DnsResolver dnsResolver;

    @Autowired
    public UploadServiceImpl(Environment environment, UploadMalwareScanGate malwareScanGate) {
        this(environment, malwareScanGate, new UploadDnsResolver());
    }

    public UploadServiceImpl(Environment environment, UploadMalwareScanGate malwareScanGate, DnsResolver dnsResolver) {
        this.environment = environment;
        this.malwareScanGate = Objects.requireNonNull(malwareScanGate);
        this.dnsResolver = Objects.requireNonNull(dnsResolver);
        properties = environment::getProperty;
    }

    private static CloseableHttpClient createHttpClient(Environment environment, DnsResolver dnsResolver) {
        return HttpClientBuilderFactory.custom(environment::getProperty)
                .disableRedirectHandling() // don't bypass URI allowedHostList or risk leaking credentials
                .disableCookieManagement() // don't share cookie state between uploaders
                .setDnsResolver(dnsResolver)
                .build();
    }

    @PostConstruct
    public synchronized void start() {
        if (started) {
            return;
        }
        httpClient = createHttpClient(environment, dnsResolver);
        started = true;
    }

    @PreDestroy
    public synchronized void stop() throws IOException {
        if (!started) {
            return;
        }
        started = false;
        try {
            httpClient.close();
        } finally {
            httpClient = null;
        }
    }

    @Override
    public ResponseEntity<Upload> handleUpload(UploadHandler handler, String mimetype, UploadDTO uploadDTO, InputStream input) throws IOException {
        Upload upload = processUpload(handler, mimetype, uploadDTO, input);

        HttpStatus status = HttpStatus.CREATED;
        if (uploadDTO.chunked() && !upload.isChunksCompleted()) { // NOSONAR
            status = HttpStatus.ACCEPTED;
        }
        return ResponseEntity.status(status).body(upload);
    }

    @Override
    public Upload processUpload(UploadHandler handler, String mediaType, UploadDTO uploadDTO, InputStream input) throws IOException, RepositoryException {
        try (var temporary = new TemporaryUploadBlob()) {
            return processUpload(handler, mediaType, uploadDTO, input, temporary);
        }
    }

    private Upload processUpload(UploadHandler handler, String mediaType, UploadDTO uploadDTO, InputStream input,
            TemporaryUploadBlob temporary) throws IOException {
        StopWatch stopWatch = StopWatch.createStarted();
        Upload upload = getUploadFromId(handler, uploadDTO.id());

        String mimeType;
        String encoding;
        Blob blob;
        if (CONTENT_TYPE_URI_LIST.equals(mediaType)) {
            UploadExternalUriClient externalUriManager = new UploadExternalUriClient(httpClient, properties);
            UriWithHeaders uriWithHeaders;
            try {
                uriWithHeaders = UriWithHeaders.of(input);
            } catch (URISyntaxException e) { // NOSONAR
                throw new RepositoryException(e.getInput(), e, BAD_REQUEST.getStatusCode());
            }
            try (CloseableHttpResponse response = externalUriManager.downloadResourceFromURI(uriWithHeaders)) {
                UploadExternalUriClient.MimeTypeAndEncoding mimeTypeAndEncoding = externalUriManager.getMimeTypeAndEncoding(response);
                // an explicit mimeType request parameter wins over the one advertised by the external resource, which
                // may be generic (application/octet-stream) when the caller knows the actual type
                // mimetype text/uri-list is excluded from this rule, as this is used sometimes declared as mimetype by mistake
                if (StringUtils.isNotBlank(uploadDTO.queryMimeType()) && !uploadDTO.queryMimeType().equals(CONTENT_TYPE_URI_LIST)) {
                    mimeType = uploadDTO.queryMimeType();
                } else {
                    mimeType = mimeTypeAndEncoding.mimeType();
                }
                encoding = mimeTypeAndEncoding.encoding();
                var content = response.getEntity().getContent();
                blob = temporary.read(content);
            }
        } else {
            mimeType = uploadDTO.queryMimeType();
            encoding = uploadDTO.queryEncoding();
            String bodyEncoding = uploadDTO.bodyEncoding();

            if (BODY_ENCODING_BASE64.equals(bodyEncoding)) {
                // decode Base64 with STRICT decoding policy (forbid truncated trailing bits)
                input = Base64InputStream.builder()
                                         .setInputStream(input)
                                         .setBaseNCodec(Base64.builder().setDecodingPolicy(CodecPolicy.STRICT).get())
                                         .get();
            } else if (StringUtils.isNotBlank(bodyEncoding)) {
                throw new RepositoryException("Invalid bodyEncoding", BAD_REQUEST.getStatusCode());
            }

            blob = temporary.read(input);
        }
        long received = stopWatch.getTime(TimeUnit.MILLISECONDS);
        if (StringUtils.isBlank(mimeType)) {
            if (mediaType == null || mediaType.isBlank()) {
                mediaType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
            }
            mimeType = mediaType;
        }
        // sanity check on mimeType value, in case client uses
        // "mimeType=text/plain;charset=UTF-8" as a single request parameter (see NXP-30357)
        if (StringUtils.isNotBlank(mimeType)) {
            HeaderElement headerElement = BasicHeaderValueParser.parseHeaderElement("mimeType=" + mimeType, null);
            mimeType = headerElement.getValue();
            for (NameValuePair param : headerElement.getParameters()) {
                if (param.getName().equalsIgnoreCase("charset")) {
                    String s = param.getValue();
                    if (!isBlank(s)) {
                        encoding = s;
                    }
                    break;
                }
            }
        }

        // the content type and encoding are stored on the blob and sent back when it is downloaded, the encoding
        // appended to the content type as a charset, so refuse a pair that could not be sent back as a header.
        // Both branches below put them on a blob, hence the check here.
        if (!ContentTypes.isWellFormed(mimeType)) {
            throw new RepositoryException("Invalid mimeType", BAD_REQUEST.getStatusCode());
        }
        if (!ContentTypes.isWellFormed(mimeType, encoding)) {
            // the content type passed on its own just above, so the encoding is what this request got wrong
            throw new RepositoryException("Invalid encoding", BAD_REQUEST.getStatusCode());
        }

        long uploadedSize = blob.getLength();
        String fileName = uploadDTO.fileName();
        boolean chunked = uploadDTO.chunked();
        Integer chunkIndex = uploadDTO.chunkIndex();
        Integer chunkCount = uploadDTO.chunkCount();
        if (uploadedSize >= 0) {
            var filenameSanitized = fileName == null ? fileName : fileName.replaceAll("[\n\r]", "_");
            if (chunked) {
                if (chunkIndex == null || chunkCount == null) {
                    throw new RepositoryException(
                            "Both chunkIndex and chunkCount must be provided to perform an upload in chunks.",
                            BAD_REQUEST.getStatusCode());
                }
                log.debug("Uploading chunk [index={} / total={}] ({}) for file {}", chunkIndex,
                        chunkCount, uploadedSize, filenameSanitized);
                // addChunk tells us whether this request stored the last missing chunk; asking it after the fact
                // rather than predicting beforehand is what makes concurrent chunk uploads concatenate exactly once
                if (upload.addChunk(blob, fileName, mimeType, encoding, chunkCount, chunkIndex)) {
                    // addChunk has already marked the upload PROCESSING, atomically with storing the last chunk
                    awaitProcessingStatusBarrier();
                    upload.getBlob(); // trigger chunks concatenation, which takes some time
                    long stored = stopWatch.getTime(TimeUnit.MILLISECONDS);
                    malwareScanGate.onBlobStored(upload);
                    logStored(upload, uploadedSize, stopWatch, received, stored);
                }
            } else {
                log.debug("Uploading file {} ({})", filenameSanitized, uploadedSize);
                if (StringUtils.isBlank(fileName)) {
                    fileName = DEFAULT_FILE_NAME;
                }
                blob.setFilename(fileName);
                blob.setMimeType(mimeType);
                blob.setEncoding(encoding);
                upload.addBlob(blob);
                long stored = stopWatch.getTime(TimeUnit.MILLISECONDS);
                malwareScanGate.onBlobStored(upload);
                logStored(upload, uploadedSize, stopWatch, received, stored);
            }
        }
        return upload;
    }

    private static void logStored(Upload upload, long size, StopWatch stopWatch, long received, long stored) {
        if (log.isDebugEnabled()) {
            long total = stopWatch.getTime(TimeUnit.MILLISECONDS);
            // the last step sets PROCESSING (waiting for the malware scan) or READY, it doesn't include the scan itself
            log.debug(BYPASS_CONDENSING,
                    "Upload {} ({} bytes) stored in {} ms: upload created and content read {} ms, "
                            + "content written to the transient store {} ms, upload status set {} ms", upload.getId(),
                    size, total, received, stored - received, total - stored);
        }
    }

    /** Lets tests observe the {@link UploadStatus#PROCESSING} status while the chunks are being concatenated. */
    private void awaitProcessingStatusBarrier() {
        if (_testProcessingStatusBarrier == null) {
            return;
        }
        try {
            // inform test thread that processing status is set
            _testProcessingStatusBarrier.await(10, SECONDS);
            // wait for test thread to have observed status
            _testProcessingStatusBarrier.await(10, SECONDS);
        } catch (InterruptedException e) {
            // await clears the interrupt status, so restore it for whoever runs this thread next
            Thread.currentThread().interrupt();
            throw new RepositoryException(e);
        } catch (BrokenBarrierException | TimeoutException e) {
            throw new RepositoryException(e);
        }
    }

    private Upload getUploadFromId(UploadHandler handler, String uploadId) {
        Upload upload;
        if (StringUtils.isBlank(uploadId)) {
            upload = handler.newUpload();
            upload.clearProperties();
        } else {
            upload = handler.getUpload(uploadId);
            if (upload == null) {
                throw new RepositoryException(NOT_FOUND.getStatusCode());
            }
        }
        return upload;
    }

    private static class TemporaryUploadBlob implements AutoCloseable {
        private Path file;

        TemporaryUploadBlob() {}

        Blob read(InputStream input) throws IOException {
            Objects.requireNonNull(input);
            try {
                file = Files.createTempFile("nxblob-", ".tmp");
                try (var output = Files.newOutputStream(file)) {
                    input.transferTo(output);
                }
                return new FileBlob(file.toFile(), true);
            } finally {
                try {
                    input.close();
                } catch (IOException e) {
                    log.warn("Failed to close upload input stream", e);
                }
            }
        }

        @Override
        public void close() {
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    log.warn("Failed to remove upload request temporary file {}", file, e);
                }
            }
        }
    }
}
