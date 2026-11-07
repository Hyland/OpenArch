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
package com.hyland.openarch.ecm.blob;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobStore;
import com.hyland.openarch.ecm.core.blob.BlobStoreBlobProvider;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobStore;
import com.hyland.openarch.ecm.core.blob.KeyStrategyDigest;
import com.hyland.openarch.ecm.core.blob.NativeBlobStoreTest;

/** Native Spring counterpart to the shared contract for two stores of the same cloud-provider type. */
public abstract class NativeCloudBlobStoreTest extends NativeBlobStoreTest {

    private final List<String> asyncDigestRequests = new ArrayList<>();

    @Override
    protected void asyncDigestRequested(String provider, String key) {
        asyncDigestRequests.add(provider + ":" + key);
    }

    @AfterEach
    @Override
    public void tearDown() throws IOException {
        try {
            if (blobService != null) {
                BlobProvider otherProvider = blobService.getBlobProvider("other");
                BlobStore otherStore = ((BlobStoreBlobProvider) otherProvider).getStore();
                otherStore.clear();
            }
        } finally {
            super.tearDown();
        }
    }

    @Test
    public void testCopyIsOptimized() {
        BlobProvider otherProvider = blobService.getBlobProvider("other");
        BlobStore otherStore = ((BlobStoreBlobProvider) otherProvider).getStore();
        org.junit.jupiter.api.Assertions.assertTrue(bs.copyBlobIsOptimized(otherStore));
        InMemoryBlobStore memoryStore = new InMemoryBlobStore("other", "mem", null, new KeyStrategyDigest("MD5"), services);
        org.junit.jupiter.api.Assertions.assertFalse(bs.copyBlobIsOptimized(memoryStore));
    }

    @Test
    public void testCopyFromCloudBlobStore() throws IOException {
        testCopyOrMoveFromCloudBlobStore(false);
    }

    @Test
    public void testMoveFromCloudBlobStore() throws IOException {
        testCopyOrMoveFromCloudBlobStore(true);
    }

    protected void testCopyOrMoveFromCloudBlobStore(boolean atomicMove) throws IOException {
        org.junit.jupiter.api.Assumptions.assumeFalse(bp.isTransactional(),
                "low-level copy/move not tested in transactional blob store");

        BlobProvider otherProvider = blobService.getBlobProvider("other");
        BlobStore sourceStore = ((BlobStoreBlobProvider) otherProvider).getStore();
        String key1 = useDeDuplication() ? FOO_SHA256 : ID1;
        String key2 = useDeDuplication() ? key1 : ID2;
        org.junit.jupiter.api.Assertions.assertNull(bs.copyOrMoveBlob(key2, sourceStore, key1, atomicMove));
        org.junit.jupiter.api.Assertions.assertEquals(key1, sourceStore.writeBlob(blobContext(ID1, FOO)));
        String key3 = bs.copyOrMoveBlob(key2, sourceStore, key1, atomicMove);
        org.junit.jupiter.api.Assertions.assertEquals(key2, key3);
        assertBlob(bs, key2, FOO);
        if (atomicMove) {
            assertNoBlob(sourceStore, key1);
        } else {
            assertBlob(sourceStore, key1, FOO);
        }
    }

    @Test
    public void testCopyWithNullKey() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeFalse(bp.isTransactional(),
                "low-level copy/move not tested in transactional blob store");

        InMemoryBlobStore sourceStore = new InMemoryBlobStore("source", "mem", null, new KeyStrategyDigest("MD5"),
                services);
        String sourceKey = sourceStore.writeBlob(blobContext(ID1, FOO));
        String key = bs.copyOrMoveBlob(null, sourceStore, sourceKey, false);
        org.junit.jupiter.api.Assertions.assertNotNull(key);
        org.junit.jupiter.api.Assertions.assertEquals(List.of("test:" + key),
                asyncDigestRequests);
        assertBlob(bs, key, FOO);
    }
}
