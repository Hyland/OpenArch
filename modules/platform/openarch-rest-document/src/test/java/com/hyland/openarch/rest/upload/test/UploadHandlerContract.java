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
package com.hyland.openarch.rest.upload.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.DocumentSecurityException;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.impl.blob.FileBlob;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.ecm.core.transientstore.TransientStoreServiceImpl;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreProvider;
import com.hyland.openarch.rest.upload.ChunkInfo;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadStatus;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.api.login.LoginService;

public interface UploadHandlerContract {

    String USER = SpringRepositoryTest.ADMIN_USER;

    String ALT_USER = "myOtherUser";

    RepositoryPrincipal ALT_PRINCIPAL = new UserPrincipal(ALT_USER, List.of(), false);

    UploadHandler uploadHandler();

    LoginService uploadLogins();

    TransientStoreServiceImpl uploadStores();

    default void checkCurrentUser() {
        RepositoryPrincipal pal = RepositoryPrincipal.getCurrent();
        assertNotNull(pal);
        assertEquals(USER, pal.getId());
    }

    default void cleanupTransientStore() {
        uploadStores().cleanUpStores();
    }

    @Test
    default void testUploadInit() {
        Upload upload = uploadHandler().newUpload();
        assertNotNull(upload);
        String uploadId = upload.getId();
        assertNotNull(uploadId);
        upload = uploadHandler().getUpload(uploadId);
        assertNotNull(upload);
        assertEquals(uploadId, upload.getId());
        assertFalse(upload.hasContent());

        // Check TransientStore storage size
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testUploadGet() {
        Upload upload = uploadHandler().newUpload();
        assertNotNull(upload);
        String uploadId = upload.getId();
        assertNotNull(uploadId);
        upload = uploadHandler().getUpload(uploadId);
        assertNotNull(upload);
        assertEquals(uploadId, upload.getId());

        // check upload security
        try (var __ = uploadLogins().loginPrincipal(ALT_PRINCIPAL)) {
            upload = uploadHandler().getUpload(uploadId);
            fail("Should have thrown DocumentSecurityException");
        } catch (DocumentSecurityException e) {
            assertEquals(String.format("User '%s' does not match upload '%s'", ALT_PRINCIPAL.getId(), uploadId),
                    e.getMessage());
        }
    }

    @Test
    default void testAddFileStream() throws IOException {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        Blob blob = Blobs.createBlob("Contenu accentué");
        blob.setFilename("Mon doc 1.txt");
        blob.setMimeType(TEXT_PLAIN);
        upload.addBlob(blob);
        assertTrue(upload.hasContent());

        // Check blob
        Blob blob1 = upload.getBlob();
        assertNotNull(blob1);
        assertEquals("Mon doc 1.txt", blob1.getFilename());
        assertEquals(TEXT_PLAIN, blob1.getMimeType());
        assertEquals("Contenu accentué", blob1.getString());

        // retrieve upload again to check store
        upload = uploadHandler().getUpload(uploadId);
        assertNotNull(upload);
        assertEquals(uploadId, upload.getId());
        assertTrue(upload.hasContent());
        assertEquals(blob1, upload.getBlob());
        assertEquals("Mon doc 1.txt", upload.getFileName());
        assertEquals(TEXT_PLAIN, upload.getMimeType());
        assertEquals(UTF_8, upload.getEncoding());
        assertEquals(17, upload.getFileSize());
        assertFalse(upload.isChunked());
        assertTrue(upload.getChunks().isEmpty());
        assertNull(upload.getChunkIndexes());
        assertNull(upload.getChunkCount());

        // Check TransientStore storage size
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertEquals(17, tsm.getStorageSize());

        // Clean upload
        upload.clean();
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testAddChunkStream() throws IOException {
        // Add 3 chunk streams in disorder
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();

        String fileContent = "Contenu accentué composé de 3 chunks";
        String chunk1 = "Contenu accentu";
        String chunk2 = "é composé de ";
        String chunk3 = "3 chunks";
        long fileSize = fileContent.getBytes().length;
        Blob blob1 = Blobs.createBlob(chunk1);
        Blob blob2 = Blobs.createBlob(chunk2);
        Blob blob3 = Blobs.createBlob(chunk3);
        assertEquals(0, upload.getPartialFileSize());
        upload.addChunk(blob1, "Mon doc.txt", TEXT_PLAIN, UTF_8, 3, 0);
        assertEquals(blob1.getLength(), upload.getPartialFileSize());
        upload.addChunk(blob3, "Mon doc.txt", TEXT_PLAIN, UTF_8, 3, 2);
        assertEquals(blob1.getLength() + blob3.getLength(), upload.getPartialFileSize());
        upload.addChunk(blob2, "Mon doc.txt", TEXT_PLAIN, UTF_8, 3, 1);
        assertEquals(blob1.getLength() + blob2.getLength() + blob3.getLength(), upload.getPartialFileSize());
        // reading the size does not concatenate the chunks, only completing the upload in UploadServiceImpl does
        assertEquals(fileSize, upload.getFileSize());

        assertTrue(upload.isChunked());
        assertTrue(upload.hasContent());

        // Check blob
        Blob blob = upload.getBlob();
        assertNotNull(blob);
        assertEquals("Mon doc.txt", blob.getFilename());
        assertEquals(TEXT_PLAIN, blob.getMimeType());
        assertEquals(fileContent, blob.getString());
        assertEquals(upload.getPartialFileSize(), upload.getFileSize());

        // retrieve upload again to check store
        upload = uploadHandler().getUpload(uploadId);
        assertNotNull(upload);
        assertEquals(uploadId, upload.getId());
        assertTrue(upload.hasContent());
        assertEquals(blob, upload.getBlob());
        assertTrue(upload.isChunked());
        assertEquals("Mon doc.txt", upload.getFileName());
        assertEquals(TEXT_PLAIN, upload.getMimeType());
        assertEquals(UTF_8, upload.getEncoding());
        assertEquals(fileSize, upload.getFileSize());
        assertEquals((Integer) 3, upload.getChunkCount());
        assertEquals(Arrays.asList(0, 1, 2), upload.getChunkIndexes());
        assertEquals(blob, upload.getBlob());

        // check chunks
        assertNotNull(upload.getChunks());
        assertEquals((Integer) 3, upload.getChunkCount());
        assertEquals(List.of(0, 1, 2), upload.getChunkIndexes());

        // Check transient store
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertEquals(76, tsm.getStorageSize());

        String chunkEntryKey1 = upload.getChunks().get(0);
        blob1 = ts.getBlob(chunkEntryKey1);
        assertNotNull(blob1);
        assertEquals(chunk1, blob1.getString());
        assertEquals(15, blob1.getLength());

        String chunkEntryKey2 = upload.getChunks().get(1);
        blob2 = ts.getBlob(chunkEntryKey2);
        assertNotNull(blob2);
        assertEquals(chunk2, blob2.getString());
        assertEquals(15, blob2.getLength());

        String chunkEntryKey3 = upload.getChunks().get(2);
        blob3 = ts.getBlob(chunkEntryKey3);
        assertNotNull(blob3);
        assertEquals(chunk3, blob3.getString());
        assertEquals(8, blob3.getLength());

        // Clean upload
        upload.clean();
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testUploadCleanupNoChunk() throws IOException {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertNotNull(uploadId);

        // Add non chunked file
        upload.addBlob(Blobs.createBlob("SomeContent", TEXT_PLAIN, UTF_8, "file.txt"));

        Blob blob = upload.getBlob();
        assertNotNull(blob);
        assertEquals("file.txt", blob.getFilename());

        // Upload data
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertTrue(ts.exists(uploadId));

        // Upload non chunked file
        assertTrue(blob instanceof FileBlob);
        FileBlob fileBlob = (FileBlob) blob;
        File tmpFile = fileBlob.getFile();
        assertNotNull(tmpFile);
        assertTrue(tmpFile.exists());

        upload.clean();
        // Upload data has been removed from cache as well as temporary file
        assertFalse(ts.exists(uploadId));
        assertFalse(new File(tmpFile.getPath()).exists());
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testUploadCleanupChunk() throws IOException {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertNotNull(uploadId);

        // Add chunked file
        upload.addChunk(Blobs.createBlob("Chunk 1 "), "chunkedFile.txt", TEXT_PLAIN, UTF_8, 2, 0);
        upload.addChunk(Blobs.createBlob("Chunk 2 "), "chunkedFile.txt", TEXT_PLAIN, UTF_8, 2, 1);

        Blob blob = upload.getBlob();
        assertNotNull(blob);
        assertEquals("Chunk 1 Chunk 2 ", blob.getString());

        // Upload data
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        String chunkEntryKey0 = upload.getChunks().get(0);
        String chunkEntryKey1 = upload.getChunks().get(1);
        assertTrue(ts.exists(uploadId));
        assertTrue(ts.exists(chunkEntryKey0));
        assertTrue(ts.exists(chunkEntryKey1));

        // Upload chunked file
        assertTrue(blob instanceof FileBlob);
        FileBlob chunkedFileBlob = (FileBlob) blob;
        File tmpChunkedFile = chunkedFileBlob.getFile();
        assertNotNull(tmpChunkedFile);
        assertTrue(tmpChunkedFile.exists());

        upload.clean();

        // Upload data has been removed from cache as well as temporary chunked file
        assertFalse(ts.exists(uploadId));
        assertFalse(ts.exists(chunkEntryKey0));
        assertFalse(ts.exists(chunkEntryKey1));
        assertFalse(tmpChunkedFile.exists());
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testReleaseBlobsNoChunk() throws IOException {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        upload.addBlob(Blobs.createBlob("SomeContent", TEXT_PLAIN, UTF_8, "file.txt"));

        assertNotNull(upload.getBlob());
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertTrue(ts.exists(uploadId));
        assertFalse(upload.isReleased());

        upload.releaseBlobs();

        // Upload entry is preserved so its attach status can still be polled
        assertTrue(ts.exists(uploadId));
        assertTrue(upload.isReleased());
        // ...but the blob has been released (size accounting goes back to 0; the actual on-disk
        // file is reclaimed by the blob provider's GC in production, or by the next remove(id))
        assertEquals(0, tsm.getStorageSize());
        // getBlob() must not try to re-create or re-store anything
        assertNull(upload.getBlob());
        assertEquals(0, tsm.getStorageSize());
        // re-reading the upload from the store sees the released state
        Upload reloaded = uploadHandler().getUpload(uploadId);
        assertNotNull(reloaded);
        assertTrue(reloaded.isReleased());
        assertNull(reloaded.getBlob());
    }

    @Test
    default void testReleaseBlobsChunk() throws IOException {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        upload.addChunk(Blobs.createBlob("Chunk 1 "), "chunkedFile.txt", TEXT_PLAIN, UTF_8, 2, 0);
        upload.addChunk(Blobs.createBlob("Chunk 2 "), "chunkedFile.txt", TEXT_PLAIN, UTF_8, 2, 1);

        assertNotNull(upload.getBlob());
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        String chunkEntryKey0 = upload.getChunks().get(0);
        String chunkEntryKey1 = upload.getChunks().get(1);
        assertTrue(ts.exists(uploadId));
        assertTrue(ts.exists(chunkEntryKey0));
        assertTrue(ts.exists(chunkEntryKey1));
        assertFalse(upload.isReleased());

        upload.releaseBlobs();

        // Upload entry is preserved so its attach status can still be polled
        assertTrue(ts.exists(uploadId));
        assertTrue(upload.isReleased());
        // ...but the chunk entries are gone (including their on-disk files) and the size
        // accounting goes back to 0 (the assembled blob's file is reclaimed by the blob
        // provider's GC in production, or by the next remove(id))
        assertFalse(ts.exists(chunkEntryKey0));
        assertFalse(ts.exists(chunkEntryKey1));
        assertEquals(0, tsm.getStorageSize());
        // getBlob() must short-circuit; in particular it must NOT rebuild and re-store an empty
        // assembled blob from the (now missing) chunks
        assertNull(upload.getBlob());
        assertEquals(0, tsm.getStorageSize());
        // Chunked metadata (filename/mime/encoding/chunkIndexes) is preserved so polling clients
        // still see the original upload info alongside the attach status
        Upload reloaded = uploadHandler().getUpload(uploadId);
        assertNotNull(reloaded);
        assertTrue(reloaded.isReleased());
        assertTrue(reloaded.isChunked());
        assertEquals("chunkedFile.txt", reloaded.getFileName());
        assertEquals(TEXT_PLAIN, reloaded.getMimeType());
        assertEquals(UTF_8, reloaded.getEncoding());
        assertEquals((Integer) 2, reloaded.getChunkCount());
        assertEquals(List.of(0, 1), reloaded.getChunkIndexes());
        assertNull(reloaded.getBlob());
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testUploadConcurrency() throws Exception {
        // Initialize uploads with one file concurrently
        int nbUploads = 100;
        String[] uploadIds = new String[nbUploads];
        ThreadPoolExecutor tpe = new ThreadPoolExecutor(5, 5, 500L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(nbUploads + 1));

        RepositoryPrincipal testUser = RepositoryPrincipal.getCurrent();
        for (int i = 0; i < nbUploads; i++) {
            final int uploadIndex = i;
            tpe.submit(() -> {
                try (var __ = uploadLogins().loginPrincipal(testUser)) {
                    Upload upload = uploadHandler().newUpload();
                    String uploadId = upload.getId();
                    upload.addBlob(Blobs.createBlob("SomeContent_" + uploadId, TEXT_PLAIN, UTF_8, "MyUploadFile.txt"));
                    uploadIds[uploadIndex] = uploadId;
                }
            });
        }
        tpe.shutdown();
        boolean finish = tpe.awaitTermination(20, TimeUnit.SECONDS);
        assertTrue(finish, "timeout");

        // Check uploads
        for (String upload : uploadIds) {
            assertNotNull(upload);
        }
        // Test indexes 0, 9, 99, ..., nbFiles - 1
        int nbDigits = (int) (Math.log10(nbUploads) + 1);
        int divisor = nbUploads;
        for (int i = 0; i < nbDigits; i++) {
            int index = nbUploads / divisor - 1;
            String uploadId = uploadIds[index];
            Blob blob = uploadHandler().getUpload(uploadId).getBlob();
            assertNotNull(blob);
            assertEquals("MyUploadFile.txt", blob.getFilename());
            assertEquals("SomeContent_" + uploadId, blob.getString());
            divisor = divisor / 10;
        }

        // Check storage size
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertTrue(tsm.getStorageSize() > 12 * nbUploads);

        // Clean uploads
        for (String uploadId : uploadIds) {
            uploadHandler().getUpload(uploadId).clean();
        }
        assertEquals(0, tsm.getStorageSize());
    }

    @Test
    default void testChunkConcurrency() throws Exception {
        // Initialize an upload
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertNotNull(uploadId);

        // Add chunks concurrently, on the very same Upload instance
        int nbChunks = 5;
        long expectedSize = addChunksConcurrently(nbChunks, chunkIndex -> upload);

        // Check chunked file
        assertTrue(upload.isChunked());
        assertChunksAssembled(upload, nbChunks, expectedSize);

        // Check storage size
        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertTrue(tsm.getStorageSize() > 17 * nbChunks);

        // Clean upload
        upload.clean();
        assertEquals(0, tsm.getStorageSize());
    }

    /**
     * Same as {@link #testChunkConcurrency()} but with one {@link Upload} instance per chunk, which is how concurrent
     * chunk uploads reach the store in production: every HTTP request builds its own {@code Upload}. Only the store
     * can serialise the parameter updates here, the instance monitor cannot.
     */
    @Test
    default void testChunkConcurrencyDistinctUploadInstances() throws Exception {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertNotNull(uploadId);

        RepositoryPrincipal testUser = RepositoryPrincipal.getCurrent();
        int nbChunks = 5;
        // getUpload performs a principal check, hence the login in each task
        long expectedSize = addChunksConcurrently(nbChunks, chunkIndex -> {
            try (var _ = uploadLogins().loginPrincipal(testUser)) {
                return uploadHandler().getUpload(uploadId);
            }
        });

        // re-read the upload from the store: it must see every chunk
        Upload reloaded = uploadHandler().getUpload(uploadId);
        assertNotNull(reloaded);
        assertTrue(reloaded.isChunked());
        assertChunksAssembled(reloaded, nbChunks, expectedSize);

        TransientStore ts = uploadHandler().getTransientStore();
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        assertTrue(tsm.getStorageSize() > 17 * nbChunks);

        reloaded.clean();
        assertEquals(0, tsm.getStorageSize());
    }

    /**
     * Adds {@code nbChunks} chunks concurrently to the uploads returned by {@code uploadSupplier}, checks that exactly
     * one {@code addChunk} call reported the upload as completed, and returns the total size of the chunks added.
     */
    default long addChunksConcurrently(int nbChunks, IntFunction<Upload> uploadSupplier) throws Exception {
        return addChunksConcurrently(nbChunks, uploadSupplier, chunkIndex -> nbChunks);
    }

    /** Same as above, each chunk announcing the chunk count {@code chunkCount} returns for its index. */
    default long addChunksConcurrently(int nbChunks, IntFunction<Upload> uploadSupplier, IntUnaryOperator chunkCount)
            throws Exception {
        ThreadPoolExecutor tpe = new ThreadPoolExecutor(5, 5, 500L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(nbChunks + 1));

        List<Future<Boolean>> completions = new ArrayList<>(nbChunks);
        long expectedSize = 0;
        for (int i = 0; i < nbChunks; i++) {
            final int chunkIndex = i;
            String content = "SomeChunkContent_" + chunkIndex + " ";
            expectedSize += content.getBytes(StandardCharsets.UTF_8).length;
            completions.add(tpe.submit(() -> uploadSupplier.apply(chunkIndex)
                                                           .addChunk(Blobs.createBlob(content), "MyChunkedFile.txt",
                                                                   TEXT_PLAIN, UTF_8,
                                                                   chunkCount.applyAsInt(chunkIndex), chunkIndex)));
        }
        tpe.shutdown();
        boolean finish = tpe.awaitTermination(20, TimeUnit.SECONDS);
        assertTrue(finish, "timeout");

        // surface any exception thrown by a task instead of letting it vanish, and check the completion flag
        int nbCompleted = 0;
        for (Future<Boolean> completion : completions) {
            if (Boolean.TRUE.equals(completion.get(20, TimeUnit.SECONDS))) {
                nbCompleted++;
            }
        }
        assertEquals(1, nbCompleted, "exactly one addChunk call must report the upload as completed");
        return expectedSize;
    }

    /** Concurrent chunks of an upload whose count only its last chunk knows: it is still completed exactly once. */
    @Test
    default void testChunkConcurrencyCountKnownOnlyByLastChunk() throws Exception {
        String uploadId = uploadHandler().newUpload().getId();
        RepositoryPrincipal testUser = RepositoryPrincipal.getCurrent();
        int nbChunks = 5;
        long expectedSize = addChunksConcurrently(nbChunks, chunkIndex -> {
            try (var _ = uploadLogins().loginPrincipal(testUser)) {
                return uploadHandler().getUpload(uploadId);
            }
        }, chunkIndex -> chunkIndex == nbChunks - 1 ? nbChunks : Integer.MAX_VALUE);
        assertChunksAssembled(uploadHandler().getUpload(uploadId), nbChunks, expectedSize);
    }

    @Test
    default void testChunkLoweringCount() throws IOException {
        Upload upload = uploadHandler().newUpload();
        assertFalse(upload.addChunk(Blobs.createBlob("a"), "f.txt", TEXT_PLAIN, UTF_8, Integer.MAX_VALUE, 0));
        assertFalse(upload.addChunk(Blobs.createBlob("b"), "f.txt", TEXT_PLAIN, UTF_8, Integer.MAX_VALUE, 1));
        long storageSize = ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize();
        Map<String, Object> params = uploadHandler().getTransientStore().getParameters(upload.getId());

        // below a recorded chunk: rejected, and nothing recorded
        Blob tooFew = Blobs.createBlob("x");
        assertThrows(RepositoryException.class, () -> upload.addChunk(tooFew, "f.txt", TEXT_PLAIN, UTF_8, 1, 0));
        assertEquals(params, uploadHandler().getTransientStore().getParameters(upload.getId()));
        assertEquals(storageSize, ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize());

        // a retry of a recorded chunk announcing the real count completes the upload, as nothing is missing
        assertTrue(upload.addChunk(Blobs.createBlob("B"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals(UploadStatus.PROCESSING, upload.getStatus());
        assertEquals("aB", upload.getBlob().getString());
    }

    /**
     * A client raising the chunk count along the way gets its upload completed at the lowest count it announced: a
     * chunk beyond that count must then be rejected, not ignored as a late retry would be, or the client would never
     * learn that its file was cut short.
     */
    @Test
    default void testChunkBeyondCountOfCompleteUploadIsRejected() throws IOException {
        Upload upload = uploadHandler().newUpload();
        assertFalse(upload.addChunk(Blobs.createBlob("a"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0));
        assertTrue(upload.addChunk(Blobs.createBlob("b"), "f.txt", TEXT_PLAIN, UTF_8, 3, 1));
        long storageSize = ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize();

        Blob beyond = Blobs.createBlob("c");
        assertThrows(RepositoryException.class, () -> upload.addChunk(beyond, "f.txt", TEXT_PLAIN, UTF_8, 3, 2));
        assertEquals(storageSize, ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize(),
                "the rejected chunk's blob is removed");
        assertEquals("ab", upload.getBlob().getString());
    }

    /** A late retry of a chunk of a complete upload is ignored, even though it doesn't know the chunk count. */
    @Test
    default void testRetryWithUnknownCountAfterCompletionIsIgnored() throws IOException {
        Upload upload = uploadHandler().newUpload();
        assertFalse(upload.addChunk(Blobs.createBlob("a"), "f.txt", TEXT_PLAIN, UTF_8, Integer.MAX_VALUE, 0));
        assertTrue(upload.addChunk(Blobs.createBlob("b"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        Map<String, Object> params = uploadHandler().getTransientStore().getParameters(upload.getId());

        assertFalse(upload.addChunk(Blobs.createBlob("A"), "f.txt", TEXT_PLAIN, UTF_8, Integer.MAX_VALUE, 0));
        assertEquals(params, uploadHandler().getTransientStore().getParameters(upload.getId()));
        assertEquals("ab", upload.getBlob().getString());
    }

    /**
     * Random interleavings of chunks announcing the real or an unknown count, each sent twice, half of them through a
     * shared {@link Upload} instance and half through one of their own: every upload is completed exactly once.
     */
    @Test
    default void testExactlyOnceCompletionWithRandomCountsAndRetries() throws Exception {
        assertExactlyOnceCompletion(uploadHandler(), 4, 100);
    }

    /** See {@link #testExactlyOnceCompletionWithRandomCountsAndRetries()}. */
    static void assertExactlyOnceCompletion(UploadHandler handler, int nbChunks, int nbUploads) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            for (int u = 0; u < nbUploads; u++) {
                Upload shared = handler.newUpload();
                String expected = "";
                List<Callable<Boolean>> calls = new ArrayList<>();
                for (int i = 0; i < nbChunks; i++) {
                    int chunkIndex = i;
                    expected += "x" + i;
                    for (int retry = 0; retry < 2; retry++) {
                        // the last chunk always knows the count, the others only sometimes
                        int chunkCount = i == nbChunks - 1 || ThreadLocalRandom.current().nextBoolean() ? nbChunks
                                : Integer.MAX_VALUE;
                        // getUpload checks the principal, so it is called here rather than in the executor
                        Upload upload = retry == 0 ? shared : handler.getUpload(shared.getId());
                        calls.add(() -> upload.addChunk(Blobs.createBlob("x" + chunkIndex), "f.txt", TEXT_PLAIN,
                                UTF_8, chunkCount, chunkIndex));
                    }
                }
                Collections.shuffle(calls);
                int nbCompleted = 0;
                for (Future<Boolean> completion : executor.invokeAll(calls, 20, TimeUnit.SECONDS)) {
                    nbCompleted += Boolean.TRUE.equals(completion.get()) ? 1 : 0;
                }
                assertEquals(1, nbCompleted, "exactly one addChunk call must report upload " + u + " as completed");
                Upload reloaded = handler.getUpload(shared.getId());
                assertEquals(UploadStatus.PROCESSING, reloaded.getStatus());
                assertEquals((Integer) nbChunks, reloaded.getChunkCount());
                assertEquals(expected, reloaded.getBlob().getString());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    /** Checks that the given upload sees all of its chunks and assembles them into the expected blob. */
    default void assertChunksAssembled(Upload upload, int nbChunks, long expectedSize) throws IOException {
        assertEquals((Integer) nbChunks, upload.getChunkCount());
        assertEquals(IntStream.range(0, nbChunks).boxed().toList(), upload.getChunkIndexes());
        assertEquals(Boolean.TRUE, upload.isChunksCompleted());
        assertEquals(expectedSize, upload.getPartialFileSize());

        Blob blob = upload.getBlob();
        assertNotNull(blob);
        assertEquals(expectedSize, blob.getLength());
        assertEquals(expectedSize, upload.getFileSize());
        int nbOccurrences = 0;
        Matcher m = Pattern.compile("SomeChunkContent_").matcher(blob.getString());
        while (m.find()) {
            nbOccurrences++;
        }
        assertEquals(nbChunks, nbOccurrences);
    }

    @Test
    default void testAddChunkTwiceSameIndex() throws IOException {
        Upload upload = uploadHandler().newUpload();

        // re-uploading a chunk index replaces it instead of counting it twice
        assertFalse(upload.addChunk(Blobs.createBlob("0123456789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0));
        assertEquals(10, upload.getPartialFileSize());
        String firstEntryKey = upload.getChunks().get(0);
        assertFalse(upload.addChunk(Blobs.createBlob("01234567890123456789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0));
        assertEquals(20, upload.getPartialFileSize());
        assertEquals(List.of(0), upload.getChunkIndexes());
        // ...by writing a new version of it rather than overwriting the blob of the previous one
        String secondEntryKey = upload.getChunks().get(0);
        assertNotEquals(firstEntryKey, secondEntryKey);
        TransientStore ts = uploadHandler().getTransientStore();
        assertEquals("0123456789", ts.getBlob(firstEntryKey).getString());
        assertEquals("01234567890123456789", ts.getBlob(secondEntryKey).getString());
        assertEquals(Boolean.FALSE, upload.isChunksCompleted());

        // only the chunk that completes the upload reports completion
        assertTrue(upload.addChunk(Blobs.createBlob("abcde"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals(25, upload.getPartialFileSize());
        assertEquals("01234567890123456789abcde", upload.getBlob().getString());
        assertEquals(upload.getPartialFileSize(), upload.getFileSize());
        assertEquals(Boolean.TRUE, upload.isChunksCompleted());
    }

    @Test
    default void testChunkCostsOneParameter() {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        upload.addChunk(Blobs.createBlob("0123456789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0);

        // the whole parameter document is re-serialized on every chunk upload, so a chunk must cost a single
        // parameter: its index holds its entry key, which ends with its version and size
        TransientStore ts = uploadHandler().getTransientStore();
        Map<String, Object> params = ts.getParameters(uploadId);
        String value = (String) params.get("0");
        assertTrue(value.matches(Pattern.quote(uploadId) + "_0_-?\\d+_10"), "unexpected chunk parameter: " + value);
        assertTrue(params.keySet().stream().noneMatch(name -> name.startsWith("chunkSize.")),
                "a chunk must not add a separate size parameter");
        assertEquals(value, upload.getChunks().get(0));
    }

    /**
     * Nodes predating HXCS-8946 take the value of a chunk parameter as the chunk's entry key. During a rolling
     * deployment such a node may concatenate an upload a newer node wrote chunks to, so that must keep working.
     */
    @Test
    default void testChunkParametersAreEntryKeysForOlderNodes() throws IOException {
        Upload upload = uploadHandler().newUpload();
        upload.addChunk(Blobs.createBlob("01234"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0);
        upload.addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1);

        // what the pre-HXCS-8946 ChunkInfo did: (String) value is the entry key
        TransientStore ts = uploadHandler().getTransientStore();
        Map<String, Object> params = ts.getParameters(upload.getId());
        assertEquals("01234", ts.getBlob((String) params.get("0")).getString());
        assertEquals("56789", ts.getBlob((String) params.get("1")).getString());
    }

    @Test
    default void testUnknownChunkEntryKeyCountsNoSize() {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        Map<String, Object> params = new HashMap<>();
        params.put("chunked", true);
        params.put("chunkCount", 4L);
        // legacy: no size in the key; another index's or upload's key, or no version: not this chunk's size
        params.put("0", uploadId + "_0");
        params.put("1", uploadId + "_2_abc_7");
        params.put("2", "otherUpload_2_abc_7");
        params.put("3", uploadId + "_3_7");
        ChunkInfo chunkInfo = new ChunkInfo(uploadId, params);
        assertEquals(List.of(0, 1, 2, 3), chunkInfo.getChunks().keySet().stream().sorted().toList());
        assertEquals(0, chunkInfo.getPartialFileSize());
    }

    /**
     * Two uploads of the same chunk index interleave as: A stores its blob, B stores its blob, B records its chunk, A
     * records its chunk. With one blob entry per chunk index, that left the content of B next to the size of A. Every
     * upload of a chunk now writes a version of its own, so the recorded chunk always matches its content.
     */
    @Test
    default void testConcurrentUploadsOfSameIndexStayConsistent() throws Throwable {
        // The upload expects three chunks. Chunk 0 is already present; chunks 1 and 2 are still missing.
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertFalse(upload.addChunk(Blobs.createBlob("first-"), "f.txt", TEXT_PLAIN, UTF_8, 3, 0));

        // Upload A stores its blob and is paused before recording it. While A is paused, upload B stores and records
        // another blob for the same chunk index. A then records its blob last, so A is the value that remains recorded
        // for index 1. Neither upload completes the file yet because chunk 2 is still missing.
        assertFalse(addChunkRecordingLast(uploadId, 3, Blobs.createBlob("AAAAAAAAAA"), () -> assertFalse(
                uploadHandler().getUpload(uploadId).addChunk(Blobs.createBlob("BBBBB"), "f.txt", TEXT_PLAIN, UTF_8, 3, 1))));
        Upload reloaded = uploadHandler().getUpload(uploadId);

        // The recorded entry key must identify the same blob whose size is encoded in that key. This catches the old
        // race where B's content could be paired with A's recorded size.
        assertChunksMatchRecordedSizes(reloaded);
        assertEquals("AAAAAAAAAA", uploadHandler().getTransientStore().getBlob(reloaded.getChunks().get(1)).getString());

        // Adding the final chunk completes the upload and concatenates the chunks in index order.
        assertTrue(reloaded.addChunk(Blobs.createBlob("-last"), "f.txt", TEXT_PLAIN, UTF_8, 3, 2));
        assertEquals("first-AAAAAAAAAA-last", reloaded.getBlob().getString());
    }

    /**
     * Same interleaving as {@link #testConcurrentUploadsOfSameIndexStayConsistent()}, but B completes the upload and
     * concatenates it before A records its chunk. The chunks of a complete upload can no longer change, so A is ignored
     * and cannot make the recorded chunks differ from the concatenated content.
     */
    @Test
    default void testUploadOfSameIndexAfterCompletionIsIgnored() throws Throwable {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertFalse(upload.addChunk(Blobs.createBlob("first-"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0));

        // B completes and concatenates the upload, as UploadServiceImpl does, while A is still in flight
        assertFalse(addChunkRecordingLast(uploadId, 2, Blobs.createBlob("AAAAAAAAAA"), () -> {
            Upload uploadB = uploadHandler().getUpload(uploadId);
            assertTrue(uploadB.addChunk(Blobs.createBlob("BBBBB"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
            assertEquals("first-BBBBB", uploadB.getBlob().getString());
        }));

        Upload reloaded = uploadHandler().getUpload(uploadId);
        assertChunksMatchRecordedSizes(reloaded);
        assertEquals("BBBBB", uploadHandler().getTransientStore().getBlob(reloaded.getChunks().get(1)).getString());
        assertEquals("first-BBBBB", reloaded.getBlob().getString());
        assertTrue(((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize() > 0);
        // the ignored chunk's blob was removed, as nothing references it
        reloaded.clean();
        assertEquals(0, ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize());
    }

    /**
     * Adds {@code blobA} as chunk 1 of the given upload, stalling it between storing its blob and recording its chunk
     * until {@code meanwhile} has run, and returns whether A completed the upload.
     */
    default boolean addChunkRecordingLast(String uploadId, int chunkCount, Blob blobA, Executable meanwhile)
            throws Throwable {
        CountDownLatch aStored = new CountDownLatch(1);
        CountDownLatch meanwhileDone = new CountDownLatch(1);
        Upload.TEST_BEFORE_CHUNK_COMMIT.set(blob -> {
            if (blob == blobA) {
                aStored.countDown();
                awaitLatch(meanwhileDone);
            }
        });
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            RepositoryPrincipal testUser = RepositoryPrincipal.getCurrent();
            Future<Boolean> completedByA = executor.submit(() -> {
                try (var _ = uploadLogins().loginPrincipal(testUser)) {
                    return uploadHandler().getUpload(uploadId).addChunk(blobA, "f.txt", TEXT_PLAIN, UTF_8, chunkCount, 1);
                }
            });
            assertTrue(aStored.await(10, TimeUnit.SECONDS), "A did not store its blob");
            meanwhile.execute();
            meanwhileDone.countDown();
            return completedByA.get(10, TimeUnit.SECONDS);
        } finally {
            Upload.TEST_BEFORE_CHUNK_COMMIT.set(null);
            meanwhileDone.countDown();
            executor.shutdownNow();
        }
    }

    /**
     * Many concurrent uploads, with different content, of the chunk index completing an upload: exactly one completes
     * it, the others are ignored, and the upload holds the chunk of the one that completed it.
     */
    @Test
    default void testConcurrentUploadsOfSameIndexDistinctContent() throws Exception {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        assertFalse(upload.addChunk(Blobs.createBlob("first-"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0));

        int nbUploads = 20;
        RepositoryPrincipal testUser = RepositoryPrincipal.getCurrent();
        ExecutorService executor = Executors.newFixedThreadPool(5);
        List<Future<Boolean>> completions = new ArrayList<>(nbUploads);
        String completingContent = null;
        try {
            for (int i = 0; i < nbUploads; i++) {
                // a distinct length per upload, so that a size recorded next to another upload's content shows
                String content = "x".repeat(i + 1);
                completions.add(executor.submit(() -> {
                    try (var _ = uploadLogins().loginPrincipal(testUser)) {
                        return uploadHandler().getUpload(uploadId)
                                      .addChunk(Blobs.createBlob(content), "f.txt", TEXT_PLAIN, UTF_8, 2, 1);
                    }
                }));
            }
            int nbCompleted = 0;
            for (int i = 0; i < nbUploads; i++) {
                if (Boolean.TRUE.equals(completions.get(i).get(20, TimeUnit.SECONDS))) {
                    nbCompleted++;
                    completingContent = "x".repeat(i + 1);
                }
            }
            assertEquals(1, nbCompleted, "exactly one addChunk call must report the upload as completed");
        } finally {
            executor.shutdownNow();
        }

        Upload reloaded = uploadHandler().getUpload(uploadId);
        assertChunksMatchRecordedSizes(reloaded);
        assertEquals("first-" + completingContent, reloaded.getBlob().getString());
        assertTrue(((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize() > 0);
        // the ignored chunks' blobs were removed, as nothing references them
        reloaded.clean();
        assertEquals(0, ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize());
    }

    @Test
    default void testUploadOfChunkAfterCompletionIsIgnored() throws IOException {
        Upload upload = uploadHandler().newUpload();
        upload.addChunk(Blobs.createBlob("01234"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0);
        assertTrue(upload.addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals("0123456789", upload.getBlob().getString());
        Map<String, Object> params = uploadHandler().getTransientStore().getParameters(upload.getId());

        // a late retry, e.g. after a lost response, leaves the complete upload as it is
        assertFalse(upload.addChunk(Blobs.createBlob("abcdefghij"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals(params, uploadHandler().getTransientStore().getParameters(upload.getId()));
        Upload reloaded = uploadHandler().getUpload(upload.getId());
        assertChunksMatchRecordedSizes(reloaded);
        assertEquals("0123456789", reloaded.getBlob().getString());
        assertEquals(10, reloaded.getPartialFileSize());
        assertTrue(((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize() > 0);
        reloaded.clean();
        assertEquals(0, ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize());
    }

    @Test
    default void testChunkOnNonChunkedUploadIsRejected() {
        Upload upload = uploadHandler().newUpload();
        upload.addBlob(Blobs.createBlob("whole file"));
        long storageSize = ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize();
        Map<String, Object> params = uploadHandler().getTransientStore().getParameters(upload.getId());

        Blob chunk = Blobs.createBlob("chunk");
        assertThrows(RepositoryException.class, () -> upload.addChunk(chunk, "f.txt", TEXT_PLAIN, UTF_8, 2, 0));
        assertEquals(params, uploadHandler().getTransientStore().getParameters(upload.getId()), "nothing recorded");
        assertEquals(storageSize, ((TransientStoreProvider) uploadHandler().getTransientStore()).getStorageSize(),
                "the rejected chunk's blob is removed");
    }

    /**
     * The response of every chunk upload is serialized, which reads the file size: that must not concatenate the
     * chunks, or requests that did not complete the upload would concatenate it again, concurrently.
     */
    @Test
    default void testFileSizeDoesNotConcatenateChunks() throws IOException {
        Upload upload = uploadHandler().newUpload();
        upload.addChunk(Blobs.createBlob("01234"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0);
        assertEquals(5, upload.getPartialFileSize());
        assertTrue(upload.addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals(10, upload.getPartialFileSize());

        Upload other = uploadHandler().getUpload(upload.getId());
        assertEquals(10, other.getFileSize());
        assertEquals(10, other.getPartialFileSize());
        assertNull(uploadHandler().getTransientStore().getBlob(upload.getId()), "nothing concatenated");

        // once the completing request concatenated the chunks, every request sees the size
        assertEquals("0123456789", upload.getBlob().getString());
        assertNotNull(uploadHandler().getTransientStore().getBlob(upload.getId()), "concatenated");
        assertEquals(10, other.getFileSize());
        assertEquals(10, other.getPartialFileSize());
        assertEquals(10, uploadHandler().getUpload(upload.getId()).getFileSize());
    }

    /**
     * The request storing the last chunk marks the upload PROCESSING in the same atomic write, so that neither it nor
     * a retry of that chunk can ever see an upload with all its chunks as INCOMPLETE.
     */
    @Test
    default void testStatusOfCompletedChunkedUpload() {
        Upload upload = uploadHandler().newUpload();
        assertEquals(UploadStatus.INCOMPLETE, upload.getStatus());
        assertFalse(upload.addChunk(Blobs.createBlob("01234"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0));
        assertEquals(UploadStatus.INCOMPLETE, upload.getStatus());
        assertEquals(-1, upload.getFileSize());
        assertEquals(5, upload.getPartialFileSize());

        assertTrue(upload.addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        // all the chunks are recorded, and the status changed with them
        assertEquals(UploadStatus.PROCESSING, upload.getStatus());
        assertEquals(10, upload.getFileSize());
        assertEquals(10, upload.getPartialFileSize());

        // a retry of the last chunk is ignored and does not change what the upload reports
        Upload retry = uploadHandler().getUpload(upload.getId());
        assertFalse(retry.addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals(UploadStatus.PROCESSING, retry.getStatus());
        assertEquals(10, retry.getFileSize());
        assertEquals(10, retry.getPartialFileSize());

        // explicit statuses are reported as is
        upload.setStatus(UploadStatus.READY);
        assertEquals(UploadStatus.READY, uploadHandler().getUpload(upload.getId()).getStatus());
        assertFalse(uploadHandler().getUpload(upload.getId())
                                   .addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        assertEquals(UploadStatus.READY, uploadHandler().getUpload(upload.getId()).getStatus());
    }

    @Test
    default void testMissingChunkFailsConcatenation() {
        Upload upload = uploadHandler().newUpload();
        upload.addChunk(Blobs.createBlob("01234"), "f.txt", TEXT_PLAIN, UTF_8, 2, 0);
        assertTrue(upload.addChunk(Blobs.createBlob("56789"), "f.txt", TEXT_PLAIN, UTF_8, 2, 1));
        uploadHandler().getTransientStore().remove(upload.getChunks().get(0));

        // skipping the missing chunk would yield a blob with missing bytes
        assertThrows(RepositoryException.class, upload::getBlob);
        assertEquals(UploadStatus.ERROR, upload.getStatus());
    }

    /** Checks that the size recorded for each chunk of the upload is the length of the blob recorded for it. */
    default void assertChunksMatchRecordedSizes(Upload upload) {
        TransientStore ts = uploadHandler().getTransientStore();
        Map<String, Object> params = ts.getParameters(upload.getId());
        long contentLength = 0;
        for (Map.Entry<Integer, String> chunk : upload.getChunks().entrySet()) {
            long length = ts.getBlob(chunk.getValue()).getLength();
            String recorded = (String) params.get(String.valueOf(chunk.getKey()));
            assertEquals(chunk.getValue(), recorded);
            assertEquals(length, Long.parseLong(recorded.substring(recorded.lastIndexOf('_') + 1)),
                    "size recorded for chunk " + chunk.getKey());
            contentLength += length;
        }
        assertEquals(contentLength, new ChunkInfo(upload.getId(), params).getPartialFileSize());
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                fail("timeout");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    default void testLegacyChunkParametersStayReadable() throws IOException {
        Upload upload = uploadHandler().newUpload();
        String uploadId = upload.getId();
        TransientStore ts = uploadHandler().getTransientStore();

        // an upload left in flight by pre-HXCS-8946 code: a chunk index holds its entry key, the sizes a shared
        // counter. Such an entry lives for a whole firstLevelTTL window, so it outlives any rolling deploy.
        ts.putBlob(uploadId + "_0", Blobs.createBlob("legacyZero"));
        ts.putBlob(uploadId + "_1", Blobs.createBlob("legacyOne!"));
        Map<String, Object> legacyParams = new HashMap<>();
        legacyParams.put("chunked", true);
        legacyParams.put("chunkCount", 3L);
        legacyParams.put("fileName", "f.txt");
        legacyParams.put("mimeType", TEXT_PLAIN);
        legacyParams.put("encoding", UTF_8);
        legacyParams.put("0", uploadId + "_0");
        legacyParams.put("1", uploadId + "_1");
        legacyParams.put("partialFileSize", 20L);
        ts.putParameters(uploadId, legacyParams);

        Upload legacy = uploadHandler().getUpload(uploadId);
        assertEquals(20, legacy.getPartialFileSize());
        assertEquals(List.of(0, 1), legacy.getChunkIndexes());
        assertEquals(uploadId + "_0", legacy.getChunks().get(0));
        assertEquals(uploadId + "_1", legacy.getChunks().get(1));

        // the chunk completing the upload is written in the current shape; each shape is counted exactly once
        assertTrue(legacy.addChunk(Blobs.createBlob("abcde"), "f.txt", TEXT_PLAIN, UTF_8, 3, 2));
        assertEquals(25, legacy.getPartialFileSize());
        assertEquals("legacyZerolegacyOne!abcde", legacy.getBlob().getString());
        assertEquals(25, legacy.getFileSize());
    }

}
