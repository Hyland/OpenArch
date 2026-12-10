/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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

import static org.springframework.http.HttpStatus.BAD_REQUEST;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import com.hyland.openarch.ecm.core.api.impl.blob.FileBlob;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.rest.upload.handler.UploadHandler;

/**
 * Upload Object to encapsulate all data related to an upload, especially the temporary files used for Blobs.
 * <p>
 * An upload is backed by the {@link TransientStore}.
 */

@Schema(name = "Upload", description = "UploadAPI response object")
public class Upload {

    private static final Logger log = LoggerFactory.getLogger(Upload.class);

    public static final String UPLOAD_STATUS_FIELD_NAME = "status";

    public static final String ATTACH_STATUS_FIELD_NAME = "attachStatus";

    public static final String ATTACH_DOC_ID_FIELD_NAME = "attachDocId";

    /** Parameter set on uploads whose blob storage has been freed after a successful attach. */
    public static final String RELEASED_PARAM_NAME = "released";

    /** Parameter holding the key of the stored blob that waits for its malware scan result. */
    public static final String MALWARE_SCAN_PENDING_PARAM_NAME = "malwareScanPending";

    /**
     * Parameter holding the key of the stored blob whose malware scan came back clean, or {@link #MALWARE_SCAN_EXEMPT}
     * (the upload is READY).
     */
    public static final String MALWARE_SCAN_CLEAN_PARAM_NAME = "malwareScanClean";

    /**
     * {@link #MALWARE_SCAN_CLEAN_PARAM_NAME} value of an upload exempt from malware scanning; it can't be a blob scan key.
     */
    public static final String MALWARE_SCAN_EXEMPT = "\u0000exempt";

    @Schema(name = "id", description = "Upload identifier.")
    private final String id;

    private final String user;

    @JsonIgnore
    private final TransientStore transientStore;

    @JsonIgnore
    private volatile ChunkInfo chunkInfo; // NOSONAR (ChunkInfo is immutable, so volatile is enough to publish it)

    private final Map<String, Object> properties;

    // cache
    private Boolean hasContent;

    private Blob blob;

    private UploadStatus status;

    private UploadAttachStatus attachStatus;

    private String attachDocId;

    // only used for testing
    @JsonIgnore
    public static volatile boolean _testTriggerUploadError;

    /** Only used for testing: called with the chunk blob once it is stored, before the chunk is recorded. */
    public static final AtomicReference<Consumer<Blob>> TEST_BEFORE_CHUNK_COMMIT = new AtomicReference<>();

    /**
     * Constructs an upload.
     *
     * @param id             the upload id
     * @param transientStore the transient store associated with this upload
     * @param chunkInfo      stored chunk parameters for this upload
     * @param properties     additional properties associated to this upload
     */
    public Upload(String id, TransientStore transientStore, ChunkInfo chunkInfo, Map<String, Object> properties) {
        this.id = id;
        this.user = (String) transientStore.getParameter(id, UploadHandler.USER_PARAM_NAME);
        this.transientStore = transientStore;
        this.chunkInfo = chunkInfo;
        this.properties = new HashMap<>();
        if (properties != null) {
            this.properties.putAll(properties);
        }
        this.status = UploadStatus.parse(transientStore.getParameter(id, UPLOAD_STATUS_FIELD_NAME));
    }

    public String getId() {
        return id;
    }

    @JsonIgnore
    public String getUser() {
        return user;
    }

    @JsonInclude(Include.NON_EMPTY)
    public Map<String, Object> getProperties() {
        return Collections.unmodifiableMap(properties);
    }

    public void clearProperties() {
        this.properties.clear();
    }

    @JsonProperty
    @Schema(name = "hasContent", description = "If the upload has associated content is true", accessMode = Schema.AccessMode.READ_ONLY)
    public boolean hasContent() {
        if (hasContent == null) {
            hasContent = transientStore.getParameter(id, ChunkInfo.CHUNKED_PARAM_NAME) != null;
        }
        return hasContent;
    }

    @JsonIgnore
    @Schema(name = "isChunked", description = "If the upload has chunks is true, false otherwise", accessMode = Schema.AccessMode.READ_ONLY)
    public boolean isChunked() {
        return chunkInfo != null;
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "fileName", description = "Name of the associated file of the upload.", nullable = true)
    public String getFileName() {
        if (isChunked()) {
            return chunkInfo.getFileName();
        } else {
            Blob localBlob = getBlob();
            return localBlob == null ? null : localBlob.getFilename();
        }
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "mimeType", description = "Mime type of the content.", nullable = true, example = "plain/text")
    public String getMimeType() {
        if (isChunked()) {
            return chunkInfo.getMimeType();
        } else {
            Blob localBlob = getBlob();
            return localBlob == null ? null : localBlob.getMimeType();
        }
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "encoding", description = "Encoding of the content.", nullable = true, example = "UTF-8")
    public String getEncoding() {
        if (isChunked()) {
            return chunkInfo.getEncoding();
        } else {
            Blob localBlob = getBlob();
            return localBlob == null ? null : localBlob.getEncoding();
        }
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "status", description = "Status of the upload.", nullable = true, example = "INCOMPLETE")
    public UploadStatus getStatus() {
        this.status = UploadStatus.parse(transientStore.getParameter(id, UPLOAD_STATUS_FIELD_NAME));
        return status;
    }

    @Schema(name = "fileSize", description = "File size in bytes; -1 is returned if the size in unknown.", nullable = true)
    public long getFileSize() {
        if (isChunked()) {
            if (!isChunksCompleted()) { // NOSONAR (never null)
                return -1;
            }
            // reading the size must not concatenate the chunks, as e.g. serializing the response of any chunk upload
            // does: only the request that completed the upload concatenates them, see addChunk
            if (blob == null && !isReleased()) {
                blob = getBlobFromStore(id);
            }
            // not concatenated yet: the file is exactly its chunks, so their total is its size
            return blob == null ? chunkInfo.getPartialFileSize() : blob.getLength();
        }
        Blob localBlob = getBlob();
        return localBlob == null ? -1 : localBlob.getLength();
    }

    @Schema(name = "partialFileSize", description = "Partial size in bytes. Amount of bytes for all uploaded chunks.", nullable = true)
    public long getPartialFileSize() {
        if (isChunked()) {
            return chunkInfo.getPartialFileSize();
        } else if (!isChunked() && hasContent()) {
            return getFileSize();
        }
        return 0;
    }

    public void addBlob(Blob blob) {
        // a new blob replaces the stored content: a clean scan verdict bound to the old content no longer applies. Drop
        // it and demote a READY upload to PROCESSING before the new blob is recorded, so a concurrent attach (or GET)
        // can't inherit the stale verdict in the window before the scan gate re-binds the new blob. The new blob is
        // stored under a new key (see UploadStoreAutoConfiguration), so an attach that already passed the gate never
        // gets the new bytes: it copies the old, scanned blob, or fails if the transient store has garbage-collected
        // it meanwhile.
        if (getMalwareScanClean() != null) {
            transientStore.putParameters(id, malwareScanParameters(UploadStatus.PROCESSING, null, null));
        }
        transientStore.putBlob(id, blob);
        // mark upload as non-chunked
        transientStore.putParameter(id, ChunkInfo.CHUNKED_PARAM_NAME, false);
        hasContent = true;
        // re-fetch blob
        this.blob = getBlobFromStore(id);
    }

    /**
     * Adds a chunk to this upload.
     *
     * @return {@code true} if this call stored the last missing chunk, i.e. the caller completed the upload and is
     *         responsible for concatenating the chunks. At most one call returns {@code true} for a given upload, even
     *         under concurrency or when a chunk is uploaded twice. Once the upload is complete, its chunks can no
     *         longer change: a chunk uploaded then, typically a retry whose first attempt succeeded, is ignored.
     */
    public boolean addChunk(Blob blob, String fileName, String mimeType, String encoding, int chunkCount,
            int chunkIndex) {
        // sanity check; that the entry is not a non-chunked one is checked atomically with the merge below
        if (chunkIndex < 0) {
            throw new RepositoryException(String.format("Cannot add chunk with negative index %d.", chunkIndex),
                    BAD_REQUEST.value());
        }
        if (chunkIndex >= chunkCount) {
            throw new RepositoryException(
                    String.format("Cannot add chunk with index %d to file entry %s as chunk count is %d.", chunkIndex,
                            id, chunkCount), BAD_REQUEST.value());
        }
        hasContent = true;
        // every upload of a chunk gets an entry of its own, written once and never overwritten: which upload of an
        // index wins is decided only by the param merge below, which records the entry key, ending with its size
        String chunkEntryKey = ChunkInfo.chunkEntryKey(id, chunkIndex, ChunkInfo.newChunkVersion(), blob.getLength());
        // the blob has its own KV key, so staging it first leaves a single param merge below instead of
        // several writes serialising on the per-upload params doc CAS
        transientStore.putBlob(chunkEntryKey, blob);
        Consumer<Blob> beforeChunkCommit = TEST_BEFORE_CHUNK_COMMIT.get();
        if (beforeChunkCommit != null) {
            beforeChunkCommit.accept(blob);
        }

        Map<String, Object> params = chunkParameters(fileName, mimeType, encoding, chunkIndex, chunkEntryKey);
        // the chunk count is an upper bound that a chunk may lower but never raise, so a client that doesn't know it
        // in advance can send e.g. Integer.MAX_VALUE and announce the real count with its last chunk only.
        // The state before the merge is read atomically with it, so only one request can see its own chunk as the
        // last missing one, whatever the order the chunks and the count arrive in; the merge only happens while the
        // upload is incomplete and every chunk is below the count, so the chunks the completing request concatenates
        // cannot change anymore; and the request completing the upload marks it PROCESSING in that same merge, so no
        // one can ever observe a complete upload as INCOMPLETE
        Map<String, Object> previous = transientStore.getAndPutParameters(id, current -> {
            ChunkOutcome outcome = chunkOutcome(current, chunkIndex, chunkCount);
            if (!outcome.recorded) {
                return Map.of();
            }
            Map<String, Object> merge = new HashMap<>(params);
            merge.put(ChunkInfo.CHUNK_COUNT_PARAM_NAME, effectiveChunkCount(current, chunkCount));
            if (outcome == ChunkOutcome.COMPLETED) {
                merge.put(UPLOAD_STATUS_FIELD_NAME, UploadStatus.PROCESSING.toString());
            }
            return merge;
        });
        ChunkOutcome outcome = chunkOutcome(previous, chunkIndex, chunkCount);
        if (!outcome.recorded) {
            // this chunk was never recorded, so nothing else can reference its blob
            transientStore.remove(chunkEntryKey);
            rejectUnrecorded(outcome, previous, chunkIndex, chunkCount);
        }

        // the re-read and the assignment are atomic together, so for callers sharing this instance the thread that
        // assigns last is also the one that read last, i.e. the one that saw every committed chunk
        synchronized (this) {
            chunkInfo = new ChunkInfo(id, transientStore.getParameters(id));
        }
        return outcome == ChunkOutcome.COMPLETED;
    }

    /** The parameters recording a chunk, but its chunk count, which depends on the upload's state. */
    private static Map<String, Object> chunkParameters(String fileName, String mimeType, String encoding,
            int chunkIndex, String chunkEntryKey) {
        Map<String, Object> params = new HashMap<>();
        // mark entry as chunked (idempotent, so no need to read it first)
        params.put(ChunkInfo.CHUNKED_PARAM_NAME, true);
        if (fileName != null) {
            params.put(ChunkInfo.FILE_NAME_PARAM_NAME, fileName);
        }
        if (mimeType != null) {
            params.put(ChunkInfo.MIME_TYPE_PARAM_NAME, mimeType);
        }
        if (encoding != null) {
            params.put(ChunkInfo.ENCODING_PARAM_NAME, encoding);
        }
        // one parameter per chunk, holding its entry key (with its size) and no shared counter: a retry overwrites
        // its own parameter instead of adding to it, and the superseded version is left to expire with the transient
        // store TTL
        params.put(String.valueOf(chunkIndex), chunkEntryKey);
        return params;
    }

    /** Throws the error of a chunk that was not recorded, unless it was ignored as the upload was already complete. */
    private void rejectUnrecorded(ChunkOutcome outcome, Map<String, Object> previous, int chunkIndex,
            int chunkCount) {
        switch (outcome) {
            case NON_CHUNKED -> throw new RepositoryException("Cannot add a chunk to a non chunked file entry.",
                    BAD_REQUEST.value());
            case INDEX_BEYOND_COUNT -> throw new RepositoryException(
                    String.format("Cannot add chunk with index %d to file entry %s as its chunk count is %d.",
                            chunkIndex, id, effectiveChunkCount(previous, chunkCount)), BAD_REQUEST.value());
            case COUNT_BELOW_CHUNK -> throw new RepositoryException(
                    String.format("Cannot set chunk count %d on file entry %s as it already has chunk %d.",
                            chunkCount, id, Collections.max(ChunkInfo.chunkIndexes(previous))),
                    BAD_REQUEST.value());
            case ALREADY_COMPLETE ->
                log.debug("Ignoring chunk {} of upload {}: the upload is already complete", chunkIndex, id);
            default -> throw new IllegalStateException("Chunk was recorded: " + outcome);
        }
    }

    /** What adding a chunk does to an upload. */
    private enum ChunkOutcome {
        NON_CHUNKED(false), INDEX_BEYOND_COUNT(false), COUNT_BELOW_CHUNK(false), ALREADY_COMPLETE(false),
        RECORDED(true), COMPLETED(true);

        final boolean recorded;

        ChunkOutcome(boolean recorded) {
            this.recorded = recorded;
        }
    }

    /**
     * Decides what adding the given chunk does to an upload in the given state, the one right before the merge. Pure
     * and cheap, as it is evaluated on every compare-and-set attempt of a chunk upload: it parses no chunk entry key.
     */
    private static ChunkOutcome chunkOutcome(Map<String, Object> parameters, int chunkIndex, int chunkCount) {
        if (isNonChunked(parameters)) {
            return ChunkOutcome.NON_CHUNKED;
        }
        long effectiveCount = effectiveChunkCount(parameters, chunkCount);
        // checked before completeness: a chunk beyond the count of a complete upload is no late retry, its client
        // must learn that its file was cut short
        if (chunkIndex >= effectiveCount) {
            return ChunkOutcome.INDEX_BEYOND_COUNT;
        }
        Set<Integer> indexes = ChunkInfo.chunkIndexes(parameters);
        if (!indexes.isEmpty() && Collections.max(indexes) >= effectiveCount) {
            // lowering the count would drop chunks already uploaded
            return ChunkOutcome.COUNT_BELOW_CHUNK;
        }
        // from here on every index is below the count, so reaching the count means no chunk is missing
        if (parameters.get(ChunkInfo.CHUNK_COUNT_PARAM_NAME) instanceof Number recorded
                && indexes.size() >= recorded.longValue()) {
            return ChunkOutcome.ALREADY_COMPLETE;
        }
        // a chunk lowering the count, even a retry of a recorded index, may be the one completing the upload
        int recordedAfter = indexes.size() + (indexes.contains(chunkIndex) ? 0 : 1);
        return recordedAfter == effectiveCount ? ChunkOutcome.COMPLETED : ChunkOutcome.RECORDED;
    }

    private static boolean isNonChunked(Map<String, Object> parameters) {
        return Boolean.FALSE.equals(parameters.get(ChunkInfo.CHUNKED_PARAM_NAME));
    }

    /** The chunk count once this chunk is recorded: the lowest one announced so far. */
    private static long effectiveChunkCount(Map<String, Object> parameters, int chunkCount) {
        return parameters.get(ChunkInfo.CHUNK_COUNT_PARAM_NAME) instanceof Number recorded
                ? Math.min(recorded.longValue(), chunkCount) : chunkCount;
    }

    @JsonIgnore
    public Blob getBlob() {
        if (isReleased()) {
            // blob storage has been freed after attach: nothing to return
            return null;
        }
        if (blob != null) {
            return blob;
        }
        blob = getBlobFromStore(id);
        if (blob == null && isChunked()) {
            blob = buildChunkedBlob();
        }
        return blob;
    }

    protected Blob getBlobFromStore(String key) {
        return transientStore.getBlob(key);
    }

    protected Blob buildChunkedBlob() {
        File tmpChunkedFile = null;
        try {
            if (_testTriggerUploadError) {
                throw new IOException("simulated failure");
            }
            Map<Integer, String> chunks = getChunks();
            int uploadedChunkCount = chunks.size();
            int chunkCount = getChunkCount();
            if (uploadedChunkCount != chunkCount) {
                log.warn("Cannot get blob for file entry {} as there are only {} uploaded chunks out of {}.", id,
                        uploadedChunkCount, chunkCount);
                return null;
            }
            Blob localBlob = new FileBlob(
                    Files.createTempFile("nxblob-chunks-", ".tmp").toFile(), true);
            // Temporary file made from concatenated chunks
            tmpChunkedFile = localBlob.getFile();
            // Sort chunk indexes and concatenate them to build the entire blob
            List<Integer> sortedChunkIndexes = getChunkIndexes();
            for (int index : sortedChunkIndexes) {
                Blob chunk = getBlobFromStore(chunks.get(index));
                if (chunk == null) {
                    // skipping it would silently produce a READY upload with missing bytes
                    throw new IOException("Missing chunk %d of upload %s".formatted(index, id));
                }
                appendTo(chunk, tmpChunkedFile);
            }
            localBlob.setMimeType(getMimeType());
            localBlob.setFilename(getFileName());
            localBlob.setEncoding(getEncoding());
            // store the final file
            transientStore.putBlob(id, localBlob);
            return getBlobFromStore(id);
        } catch (IOException ioe) {
            setStatus(UploadStatus.ERROR);
            throw new RepositoryException(ioe);
        } finally {
            // delete the tmp file
            if (tmpChunkedFile != null && tmpChunkedFile.exists()) {
                try {
                    Files.delete(tmpChunkedFile.toPath());
                } catch (IOException e) {
                    log.error(e.toString(), e);
                }
            }
        }
    }

    /**
     * Appends the given blob to the given file.
     */
    protected void appendTo(Blob blob, File file) throws IOException {
        try (OutputStream out = new FileOutputStream(file, true)) {
            try (InputStream in = blob.getStream()) {
                in.transferTo(out);
            }
        }
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "chunksCompleted", description = "True if the number of loaded chunks is equals to the number of chunks size.", type = "boolean")
    public Boolean isChunksCompleted() {
        if (!isChunked()) {
            return null;
        }
        return getChunks().size() == getChunkCount();
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "chunkCount", description = "Number of chunks uploaded.")
    public Integer getChunkCount() {
        if (!isChunked()) {
            return null;
        }
        return chunkInfo.getChunkCount();
    }

    @JsonIgnore
    @Schema(name = "chunks", description = "The chunks that compose the Upload.")
    public Map<Integer, String> getChunks() {
        if (!isChunked()) {
            return Map.of();
        }
        return chunkInfo.getChunks();
    }

    @JsonInclude(Include.NON_NULL)
    @ArraySchema(arraySchema = @Schema(name = "chunkIndexes", description = "The chunks that compose the Upload."))
    public List<Integer> getChunkIndexes() {
        if (!isChunked()) {
            return null;
        }
        return getChunks().keySet().stream().sorted().toList();
    }

    /**
     * Removes this upload from the store.
     * <p>
     * Security checks should be done ahead of calling this method.
     */
    public void clean() {
        // Remove upload and all related storage entries from transient store, GC will clean up the files
        var idSanitized = id.replaceAll("[\n\r]", "_");
        log.debug("Cleaning upload {}", idSanitized);

        if (isChunked()) {
            for (String chunkEntryKey : getChunks().values()) {
                transientStore.remove(chunkEntryKey);
            }
        }

        // Remove upload entry
        transientStore.remove(id);
    }

    /**
     * Releases the disk storage of this upload's blobs (chunks and concatenated blob) but keeps the upload entry alive
     * with its parameters (status, attachStatus, attachDocId, etc.) so clients can keep polling the upload info
     * endpoint to observe the attach phase outcome. The entry itself will eventually be purged by the transient store's
     * TTL.
     * <p>
     * Used after a successful document attach, instead of {@link #clean()} which would remove all data including the
     * attach status metadata.
     */
    public void releaseBlobs() {
        log.debug("Releasing blob storage for upload {}", id);
        if (isChunked()) {
            for (String chunkEntryKey : getChunks().values()) {
                transientStore.remove(chunkEntryKey);
            }
        }
        // remove the concatenated blob, but keep parameters (status, attachStatus, attachDocId, ...)
        transientStore.putBlob(id, null);
        // mark this upload's blobs as released
        transientStore.putParameter(id, RELEASED_PARAM_NAME, true);
        // forget any locally cached blob
        blob = null;
        transientStore.release(id);
    }

    /** Whether this upload's blob storage has been freed via {@link #releaseBlobs()}. */
    @JsonIgnore
    public boolean isReleased() {
        return Boolean.TRUE.equals(transientStore.getParameter(id, RELEASED_PARAM_NAME));
    }

    /** Gets the key of the stored blob that waits for its malware scan result, or {@code null}. */
    @JsonIgnore
    public String getMalwareScanPending() {
        return transientStore.getParameter(id, MALWARE_SCAN_PENDING_PARAM_NAME) instanceof String key ? key : null;
    }

    /**
     * Gets the key of the stored blob whose malware scan came back clean, {@link #MALWARE_SCAN_EXEMPT} if the upload is
     * exempt from malware scanning, or {@code null}.
     */
    @JsonIgnore
    public String getMalwareScanClean() {
        return transientStore.getParameter(id, MALWARE_SCAN_CLEAN_PARAM_NAME) instanceof String key ? key : null;
    }

    /**
     * Sets the status together with the key of the stored blob that waits for its malware scan result
     * ({@code null} if none), in a single write.
     */
    public void setStatus(UploadStatus newStatus, String malwareScanPending) {
        log.debug("Marking upload as {}, id: {}, malware scan pending: {}", newStatus, id, malwareScanPending);
        transientStore.putParameters(id, malwareScanParameters(newStatus, malwareScanPending, null));
    }

    /**
     * Marks the upload {@link UploadStatus#READY} without a malware scan. Its content is bound like a clean result, so
     * a new blob added later drops the exemption, see {@link #addBlob}.
     */
    public void setMalwareScanExempt() {
        log.debug("Marking upload as exempt from malware scanning, id: {}", id);
        transientStore.putParameters(id, malwareScanParameters(UploadStatus.READY, null, MALWARE_SCAN_EXEMPT));
    }

    /**
     * Stores the malware scan result of the given stored blob, unless the upload stopped waiting for it in the
     * meantime: the result was already stored, or another blob was uploaded.
     *
     * @return {@code true} if the result was stored
     */
    public boolean resolveMalwareScan(String malwareScanPending, UploadStatus newStatus) {
        Predicate<Map<String, Object>> waiting = current -> malwareScanPending.equals(
                current.get(MALWARE_SCAN_PENDING_PARAM_NAME))
                && UploadStatus.PROCESSING.toString().equals(current.get(UPLOAD_STATUS_FIELD_NAME));
        // a clean result binds the scanned blob's key, so the attach can check the bound blob is still the current one
        String malwareScanClean = newStatus == UploadStatus.READY ? malwareScanPending : null;
        // checked atomically with the write, so concurrent requests (or nodes) store a result only once
        return waiting.test(transientStore.getAndPutParameters(id,
                malwareScanParameters(newStatus, null, malwareScanClean), waiting));
    }

    /**
     * Drops a stale {@link UploadStatus#READY} verdict whose clean blob is not the upload's current blob, re-binding
     * the current blob (its {@code scanKey}) for scanning, and returns the resulting status.
     * <p>
     * Applied atomically only while the upload is still {@code READY}, so a concurrent resolution of the correct blob
     * is not clobbered. Unlike returning the demotion without storing it, this makes a GET and a concurrent attach
     * agree on the status.
     */
    public UploadStatus rebindForScan(String scanKey) {
        Predicate<Map<String, Object>> stillReady = current -> UploadStatus.READY.toString()
                .equals(current.get(UPLOAD_STATUS_FIELD_NAME));
        transientStore.getAndPutParameters(id, malwareScanParameters(UploadStatus.PROCESSING, scanKey, null),
                stillReady);
        return getStatus();
    }

    protected static Map<String, Object> malwareScanParameters(UploadStatus status, String malwareScanPending,
            String malwareScanClean) {
        // false rather than null when not set: not every transient store accepts null values
        return Map.of(UPLOAD_STATUS_FIELD_NAME, status.toString(), MALWARE_SCAN_PENDING_PARAM_NAME,
                malwareScanPending == null ? Boolean.FALSE : malwareScanPending, MALWARE_SCAN_CLEAN_PARAM_NAME,
                malwareScanClean == null ? Boolean.FALSE : malwareScanClean);
    }

    public void setStatus(UploadStatus newStatus) {
        log.debug("Marking upload as {}, id: {}", newStatus, id);
        transientStore.putParameter(id, UPLOAD_STATUS_FIELD_NAME, newStatus.toString());
        status = newStatus;
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "attachStatus", description = "Status of the blob attachment phase.", nullable = true)
    public UploadAttachStatus getAttachStatus() {
        Object value = transientStore.getParameter(id, ATTACH_STATUS_FIELD_NAME);
        if (value == null) {
            attachStatus = UploadAttachStatus.PENDING;
        } else {
            attachStatus = UploadAttachStatus.parse(value);
        }
        return attachStatus;
    }

    /**
     * Marks the upload as {@link UploadAttachStatus#PROCESSING}, unless an overlapping request already attached it
     * ({@link UploadAttachStatus#READY}), which must not be reverted.
     */
    public void markAttachProcessing() {
        writeAttachStatus(UploadAttachStatus.PROCESSING, null);
    }

    /**
     * Marks the upload as {@link UploadAttachStatus#ERROR}, unless an overlapping request already attached it
     * ({@link UploadAttachStatus#READY}), which must not be reverted.
     */
    public void markAttachError() {
        writeAttachStatus(UploadAttachStatus.ERROR, null);
    }

    /**
     * Marks the upload as {@link UploadAttachStatus#READY} with the id of the document it was attached to.
     */
    public void markAttachReady(String docId) {
        writeAttachStatus(UploadAttachStatus.READY, docId);
    }

    /**
     * Writes the attach status (and the document id, if any) in a single write, atomic in the store (so also across
     * nodes). READY is final for every other status: overlapping requests can consume the same upload, and a late
     * PROCESSING or ERROR (e.g. a rollback) must not turn an attachment that already committed, and released the blobs,
     * into a failure. READY itself always applies.
     */
    private void writeAttachStatus(UploadAttachStatus newStatus, String docId) {
        Predicate<Map<String, Object>> writable = current -> newStatus == UploadAttachStatus.READY
                || !UploadAttachStatus.READY.toString().equals(current.get(ATTACH_STATUS_FIELD_NAME));
        Map<String, Object> parameters = new HashMap<>();
        parameters.put(ATTACH_STATUS_FIELD_NAME, newStatus.toString());
        if (docId != null) {
            parameters.put(ATTACH_DOC_ID_FIELD_NAME, docId);
        }
        Map<String, Object> previous = transientStore.getAndPutParameters(id, parameters, writable);
        if (writable.test(previous)) {
            log.debug("Marking upload attach as {}, id: {}", newStatus, id);
            this.attachStatus = newStatus;
        }
    }

    @JsonInclude(Include.NON_NULL)
    @Schema(name = "attachDocId", description = "Id of the document to which the blob has been attached. Available when attachStatus is READY.", nullable = true)
    public String getAttachDocId() {
        this.attachDocId = (String) transientStore.getParameter(id, ATTACH_DOC_ID_FIELD_NAME);
        return attachDocId;
    }

}
