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
package com.hyland.openarch.ecm.core.blob;

import java.util.Objects;

import com.hyland.openarch.ecm.core.scheduler.ScheduledJob;
import com.hyland.openarch.runtime.api.Framework;

/**
 * Called periodically by a scheduler to delete the blobs marked for deletion, if enough time has elapsed.
 *
 * @since 2021.9
 */
public class BlobDeleteScheduledJob implements ScheduledJob {

    private final BlobService blobs;

    public BlobDeleteScheduledJob() {
        blobs = null;
    }

    public BlobDeleteScheduledJob(BlobService blobs) {
        this.blobs = Objects.requireNonNull(blobs);
    }

    @Override
    public void run() {
        BlobService blobService = blobs == null ? Framework.getService(BlobService.class) : blobs;
        if (blobService != null) {
            blobService.deleteBlobsMarkedForDeletion();
        }
    }

}
