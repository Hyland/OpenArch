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
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobServiceImpl;
import com.hyland.openarch.ecm.core.blob.BlobStore;
import com.hyland.openarch.ecm.core.blob.BlobStoreBlobProvider;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobStore;
import com.hyland.openarch.ecm.core.blob.KeyStrategyDigest;
import com.hyland.openarch.ecm.core.blob.BlobStoreTest;

/** Spring counterpart to the shared contract for two stores of the same cloud-provider type. */
public abstract class CloudBlobStoreTest extends BlobStoreTest {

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
    public void testFulltextNamespaceGarbageCollectionIsIndependent() throws IOException {
        Assumptions.assumeFalse(bp.isTransactional(), "GC not tested in transactional blob store");
        Assumptions.assumeTrue(useDeDuplication(), "Fulltext uses digest-based keys");

        var properties = new HashMap<>(providerProperties("test"));
        properties.put("namespace", "fulltext");
        context.getBean(BlobServiceImpl.class).registerBlobProvider(
                new BlobProviderConfiguration("fulltext", () -> newProvider(services), properties));
        var fulltext = ((BlobStoreBlobProvider) blobService.getBlobProvider("fulltext")).getStore();
        try {
            String foo = bs.writeBlob(blobContext(ID1, FOO));
            String bar = bs.writeBlob(blobContext(ID2, BAR));
            Assertions.assertEquals(foo, fulltext.writeBlob(blobContext(ID1, FOO)));
            Assertions.assertEquals(bar, fulltext.writeBlob(blobContext(ID2, BAR)));

            var defaultGC = bs.getBinaryGarbageCollector();
            var fulltextGC = fulltext.getBinaryGarbageCollector();
            Assertions.assertNotEquals(defaultGC.getStorageAddress(), fulltextGC.getStorageAddress());

            defaultGC.start(true);
            defaultGC.mark(foo);
            defaultGC.stop(true);
            Assertions.assertEquals(1, defaultGC.getStatus().getNumBinariesGC());
            assertBlob(bs, foo, FOO);
            assertNoBlob(bs, bar);
            assertBlob(fulltext, foo, FOO);
            assertBlob(fulltext, bar, BAR);

            fulltextGC.start(true);
            fulltextGC.mark(bar);
            fulltextGC.stop(true);
            Assertions.assertEquals(1, fulltextGC.getStatus().getNumBinariesGC());
            assertNoBlob(fulltext, foo);
            assertBlob(fulltext, bar, BAR);
            assertBlob(bs, foo, FOO);
        } finally {
            fulltext.clear();
        }
    }

    @Test
    public void testCopyIsOptimized() {
        BlobProvider otherProvider = blobService.getBlobProvider("other");
        BlobStore otherStore = ((BlobStoreBlobProvider) otherProvider).getStore();
        Assertions.assertTrue(bs.copyBlobIsOptimized(otherStore));
        InMemoryBlobStore memoryStore = new InMemoryBlobStore("other", "mem", null, new KeyStrategyDigest("MD5"), services);
        Assertions.assertFalse(bs.copyBlobIsOptimized(memoryStore));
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
        Assumptions.assumeFalse(bp.isTransactional(),
                "low-level copy/move not tested in transactional blob store");

        BlobProvider otherProvider = blobService.getBlobProvider("other");
        BlobStore sourceStore = ((BlobStoreBlobProvider) otherProvider).getStore();
        String key1 = useDeDuplication() ? FOO_SHA256 : ID1;
        String key2 = useDeDuplication() ? key1 : ID2;
        Assertions.assertNull(bs.copyOrMoveBlob(key2, sourceStore, key1, atomicMove));
        Assertions.assertEquals(key1, sourceStore.writeBlob(blobContext(ID1, FOO)));
        String key3 = bs.copyOrMoveBlob(key2, sourceStore, key1, atomicMove);
        Assertions.assertEquals(key2, key3);
        assertBlob(bs, key2, FOO);
        if (atomicMove) {
            assertNoBlob(sourceStore, key1);
        } else {
            assertBlob(sourceStore, key1, FOO);
        }
    }

    @Test
    public void testCopyWithNullKey() throws IOException {
        Assumptions.assumeFalse(bp.isTransactional(),
                "low-level copy/move not tested in transactional blob store");

        InMemoryBlobStore sourceStore = new InMemoryBlobStore("source", "mem", null, new KeyStrategyDigest("MD5"),
                services);
        String sourceKey = sourceStore.writeBlob(blobContext(ID1, FOO));
        String key = bs.copyOrMoveBlob(null, sourceStore, sourceKey, false);
        Assertions.assertNotNull(key);
        Assertions.assertEquals(List.of("test:" + key),
                asyncDigestRequests);
        assertBlob(bs, key, FOO);
    }
}
