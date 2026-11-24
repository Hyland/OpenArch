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
package com.hyland.openarch.ecm.core.blob;

import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;

/**
 * Runs all the cluster scenarios with the disk-based (sorted files) strategy, to check that the deletion-safety
 * guarantees (late remote writes, lock loss, write protection expiry) also hold with sorting and streaming.
 */
public class TestBlobGarbageCollectorClusterDisk extends TestBlobGarbageCollectorCluster {

    @Override
    protected BlobGCOptions gcOptions() {
        // tiny sort memory, to force several chunks to be merged
        return new BlobGCOptions(BlobGCOptions.DEFAULT_SLOT_PREFIX_LENGTH, true, 4_096, 1024);
    }
}
