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

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import com.hyland.openarch.runtime.kv.KeyValueService;

/** Explicit blob-store collaborators; digest requests cross the API/core module boundary through a typed callback. */
public record BlobStoreServices(Supplier<BlobService> blobs, BiConsumer<String, String> digestRequests,
        KeyValueService keyValues, Path temporaryDirectory) {

    public BlobStoreServices {
        Objects.requireNonNull(blobs);
        Objects.requireNonNull(digestRequests);
        Objects.requireNonNull(keyValues);
        Objects.requireNonNull(temporaryDirectory);
    }
}
