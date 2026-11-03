/*
 * (C) Copyright 2019-2026 Hyland (https://www.hyland.com/).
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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

import com.hyland.openarch.ecm.core.blob.binary.BinaryGarbageCollector;
import com.hyland.openarch.ecm.core.utils.BlobUtils;

/**
 * Blob store that stores nothing, useful only when there's a cache in front of it; mostly for unit tests.
 *
 * @since 11.5
 */
public class EmptyBlobStore extends AbstractBlobStore {

    protected final EmptyBlobGarbageCollector gc = new EmptyBlobGarbageCollector();

    public EmptyBlobStore(String blobProviderId, String name, KeyStrategy keyStrategy) {
        this(blobProviderId, name, keyStrategy, null);
    }

    public EmptyBlobStore(String blobProviderId, String name, KeyStrategy keyStrategy, BlobStoreServices services) {
        super(blobProviderId, name, keyStrategy, services);
    }

    @Override
    protected String writeBlobGeneric(BlobWriteContext blobWriteContext) throws IOException {
        String key = blobWriteContext.getKey();
        return key == null ? BlobUtils.randomString() : key;
    }

    @Override
    public boolean copyBlobIsOptimized(BlobStore sourceStore) {
        return false;
    }

    @Override
    public String copyOrMoveBlob(String key, BlobStore sourceStore, String sourceKey, boolean atomicMove)
            throws IOException {
        if (atomicMove) {
            sourceStore.deleteBlob(sourceKey);
        }
        return key;
    }

    @Override
    public OptionalOrUnknown<Path> getFile(String key) {
        return OptionalOrUnknown.missing();
    }

    @Override
    public OptionalOrUnknown<InputStream> getStream(String key) throws IOException {
        return OptionalOrUnknown.missing();
    }

    @Override
    public boolean readBlob(String key, Path dest) throws IOException {
        return false;
    }

    @Override
    public void deleteBlob(String key) {
        // nothing
    }

    @Override
    public void clear() {
        // nothing
    }

    @Override
    public BinaryGarbageCollector getBinaryGarbageCollector() {
        return gc;
    }

    public class EmptyBlobGarbageCollector extends AbstractGarbageCollector {

        @Override
        public String getStorageAddress() {
            return toString();
        }

        @Override
        public void computeToDelete() {
            // nothing to delete
        }

        @Override
        protected long removeUnmarkedBlob(String key, boolean delete) {
            return -1; // an empty store holds no blob for any key
        }
    }

}
