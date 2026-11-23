/*
 * (C) Copyright 2021-2026 Hyland (https://www.hyland.com/).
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

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.math.NumberUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.hyland.openarch.common.utils.IdUtils;

/**
 * Chunk information retrieved from transient store parameters.
 * <p>
 * A chunk contributes a single parameter to the entry, named after its index and holding the key of the transient
 * store entry with the chunk's blob, e.g. {@code "3": "<id>_3_4821930475120394817_1048576"} (see
 * {@link #chunkEntryKey}). Its presence records that the chunk exists, and its entry key ends with the version of the
 * chunk and its size, which is how much it contributes to {@link #getPartialFileSize()}. One parameter per chunk keeps the entry's parameter
 * document small, which matters because every chunk upload re-serializes the whole document to compare-and-set it.
 * <p>
 * Every chunk upload writes its blob under a fresh version, so a blob entry is written once and never overwritten.
 * Since the version and the size live in the same parameter, the single compare-and-set merging it decides which
 * upload of a chunk index wins, for its content and its size alike: two concurrent uploads of the same index can no
 * longer leave the content of one next to the size of the other, nor overwrite a chunk while it is being
 * concatenated. A superseded version is not referenced anymore and expires with the transient store TTL.
 * <p>
 * The value being the entry key itself, rather than just the version and size the key is derived from, keeps the
 * parameter readable by nodes predating HXCS-8946, which take the value as the chunk's entry key: during a rolling
 * deployment such a node can still concatenate an upload a newer node wrote chunks to, only its progress
 * ({@code partialFileSize}) misses those chunks.
 * <p>
 * Instances are immutable snapshots, so publishing one through a {@code volatile} field is enough to share it
 * safely: a reader either sees the previous snapshot or the new one in full, never a half-built map.
 */
public final class ChunkInfo {

    private static final Logger log = LoggerFactory.getLogger(ChunkInfo.class);

    /**
     * End of a chunk entry key, after {@code <id>_<index>_}: {@code <version>_<size>}, see {@link #chunkEntryKey}.
     * <p>
     * The version comes from {@link #newChunkVersion()}, a non-negative long in decimal, so at most 19 digits; the
     * optional sign covers {@link IdUtils#generateLongId()} returning {@link Long#MIN_VALUE}, the one value its negation
     * cannot make positive. The size is a blob length, {@code -1} when unknown; 18 digits are far more than any chunk
     * needs and can never overflow {@link Long#parseLong}.
     */
    private static final Pattern VERSION_AND_SIZE = Pattern.compile("(-?\\d{1,19})_(-?\\d{1,18})");

    public static final String CHUNKED_PARAM_NAME = "chunked";

    public static final String CHUNK_COUNT_PARAM_NAME = "chunkCount";

    public static final String FILE_NAME_PARAM_NAME = "fileName";

    public static final String MIME_TYPE_PARAM_NAME = "mimeType";

    public static final String ENCODING_PARAM_NAME = "encoding";

    /**
     * Shared counter of the size of all uploaded chunks.
     *
     * @deprecated since HXCS-8946, when each chunk started recording its own size: incrementing a shared counter
     *             cannot be done atomically with the rest of the merge, so concurrent or repeated chunk uploads lost
     *             or double counted sizes. Only read, as a fallback, so that an upload already in flight when this
     *             change is deployed keeps reporting the chunks an older node wrote. Remove once no entry can predate
     *             the change, i.e. after one {@code TransientStoreConfig#getFirstLevelTTL} window.
     */
    @Deprecated(since = "HXCS-8946")
    @SuppressWarnings("java:S1133") // removal is planned, see above
    public static final String PARTIAL_FILESIZE = "partialFileSize";

    private final Integer chunkCount;

    private final String fileName;

    private final String mimeType;

    private final String encoding;

    private final Map<Integer, String> chunks;

    private final long partialFileSize;

    public ChunkInfo(String id, Map<String, Object> parameters) {
        Long chunkCountLong = (Long) parameters.get(CHUNK_COUNT_PARAM_NAME);
        chunkCount = chunkCountLong == null ? null : chunkCountLong.intValue();
        fileName = (String) parameters.get(FILE_NAME_PARAM_NAME);
        mimeType = (String) parameters.get(MIME_TYPE_PARAM_NAME);
        encoding = (String) parameters.get(ENCODING_PARAM_NAME);
        Map<Integer, String> entryKeys = new HashMap<>();
        long size = legacyPartialFileSize(parameters);
        for (Map.Entry<String, Object> parameter : parameters.entrySet()) {
            if (!NumberUtils.isDigits(parameter.getKey())) {
                continue;
            }
            int index = Integer.parseInt(parameter.getKey());
            Object value = parameter.getValue();
            if (value instanceof String entryKey) {
                entryKeys.put(index, entryKey);
                // a negative length means unknown, not a deduction; a legacy entry key (<id>_<index>) records no
                // size, its chunk is counted by PARTIAL_FILESIZE instead
                size += Math.max(0, chunkSize(id, index, entryKey));
            } else {
                log.warn("Ignoring chunk {} of upload {}: unexpected parameter type {}", index, id, typeOf(value));
            }
        }
        chunks = Map.copyOf(entryKeys);
        partialFileSize = size;
    }

    /** Seeds the partial size with the legacy counter, so the chunks an older node wrote still count towards it. */
    @SuppressWarnings("java:S1874") // intentional use of the deprecated PARTIAL_FILESIZE as a migration fallback
    private static long legacyPartialFileSize(Map<String, Object> parameters) {
        return parameters.get(PARTIAL_FILESIZE) instanceof Number legacySize ? legacySize.longValue() : 0;
    }

    /**
     * Tells whether the given upload parameters record all of the upload's chunks. Cheaper than building a
     * {@code ChunkInfo}, as it is evaluated on every compare-and-set attempt of a chunk upload.
     */
    public static boolean isComplete(Map<String, Object> parameters) {
        if (!(parameters.get(CHUNK_COUNT_PARAM_NAME) instanceof Number expected)) {
            return false;
        }
        long recorded = 0;
        for (Map.Entry<String, Object> parameter : parameters.entrySet()) {
            if (parameter.getValue() instanceof String && NumberUtils.isDigits(parameter.getKey())) {
                recorded++;
            }
        }
        return recorded >= expected.longValue();
    }

    /** Returns the size recorded in the given chunk entry key, or {@code -1} for a legacy one, which records none. */
    private static long chunkSize(String id, int index, String entryKey) {
        String prefix = id + "_" + index + "_";
        if (!entryKey.startsWith(prefix)) {
            return -1;
        }
        Matcher versionAndSize = VERSION_AND_SIZE.matcher(entryKey).region(prefix.length(), entryKey.length());
        return versionAndSize.matches() ? Long.parseLong(versionAndSize.group(2)) : -1;
    }

    private static String typeOf(Object value) {
        return value == null ? "null" : value.getClass().getName();
    }

    /**
     * Returns a new chunk version: random, so that every upload of a chunk index writes its blob to an entry of its own.
     */
    public static String newChunkVersion() {
        return IdUtils.generateStringId();
    }

    /**
     * Key of the transient store entry holding the blob of the given version of a chunk, which is also the value of
     * the parameter recording the chunk. It ends with the chunk's size, so that a single merge of the entry's
     * parameters records the chunk's blob and its size together.
     */
    public static String chunkEntryKey(String id, int chunkIndex, String version, long size) {
        return id + "_" + chunkIndex + "_" + version + "_" + size;
    }

    public Integer getChunkCount() {
        return chunkCount;
    }

    public String getFileName() {
        return fileName;
    }

    public String getMimeType() {
        return mimeType;
    }

    public String getEncoding() {
        return encoding;
    }

    public long getPartialFileSize() {
        return partialFileSize;
    }

    @JsonIgnore
    public Map<Integer, String> getChunks() {
        return chunks;
    }

}
