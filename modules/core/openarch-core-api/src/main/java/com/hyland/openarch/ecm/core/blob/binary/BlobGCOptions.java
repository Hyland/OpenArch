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
package com.hyland.openarch.ecm.core.blob.binary;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Options of blob garbage collection.
 *
 * @param slotPrefixLength length of the blob key prefix used to partition the key space: 0 for no partitioning, 1 for
 *            16 slots, 2 for 256 slots (plus in each case the slot for keys not starting with a hexadecimal prefix).
 *            Only used by the caller that drives the runs, not by the collectors.
 * @param disk whether the candidate and referenced keys are kept in sorted files on local disk instead of in memory,
 *            which bounds the heap used by a run independently of the number of blobs (see {@code DiskGCStrategy}).
 *            Used with {@link BlobKeySlot#ALL}, as partitioning the key space is then not needed to bound memory.
 * @param diskMaxMemory maximum heap in bytes used for sorting a key file when {@code disk} is set
 * @param diskMaxTmpFiles maximum number of temporary files used for sorting a key file when {@code disk} is set
 * @param timeoutSeconds maximum transaction duration and lifetime of cluster-wide marks, in seconds; non-positive
 *            values log a warning and use {@link #DEFAULT_TIMEOUT_SECONDS}
 */
public record BlobGCOptions(int slotPrefixLength, boolean disk, long diskMaxMemory, int diskMaxTmpFiles,
        int timeoutSeconds) {

    private static final Logger log = LogManager.getLogger(BlobGCOptions.class);

    public static final int DEFAULT_SLOT_PREFIX_LENGTH = 1;

    public static final boolean DEFAULT_DISK = false;

    public static final long DEFAULT_DISK_MAX_MEMORY = 64L * 1024 * 1024;

    public static final int DEFAULT_DISK_MAX_TMP_FILES = 1024;

    public static final int DEFAULT_TIMEOUT_SECONDS = 86_400;

    public static final BlobGCOptions DEFAULT = new BlobGCOptions(DEFAULT_SLOT_PREFIX_LENGTH, DEFAULT_DISK,
            DEFAULT_DISK_MAX_MEMORY, DEFAULT_DISK_MAX_TMP_FILES);

    public BlobGCOptions(int slotPrefixLength, boolean disk, long diskMaxMemory, int diskMaxTmpFiles) {
        this(slotPrefixLength, disk, diskMaxMemory, diskMaxTmpFiles, DEFAULT_TIMEOUT_SECONDS);
    }

    public BlobGCOptions {
        // validates the length
        BlobKeySlot.partition(slotPrefixLength);
        if (diskMaxMemory <= 0) {
            throw new IllegalArgumentException("Invalid blob GC disk max memory: " + diskMaxMemory);
        }
        if (diskMaxTmpFiles <= 0) {
            throw new IllegalArgumentException("Invalid blob GC disk max temporary files: " + diskMaxTmpFiles);
        }
        if (timeoutSeconds <= 0) {
            log.warn("Invalid blob GC timeout seconds: {}; using default: {}", timeoutSeconds, DEFAULT_TIMEOUT_SECONDS);
            timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
        }
    }

    public BlobGCOptions withSlotPrefixLength(int slotPrefixLength) {
        return new BlobGCOptions(slotPrefixLength, disk, diskMaxMemory, diskMaxTmpFiles, timeoutSeconds);
    }
}
