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
package com.hyland.openarch.rest.upload.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;

import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.transientstore.TransientStoreServiceImpl;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.rest.upload.Upload;
import com.hyland.openarch.rest.upload.UploadAttachStatus;
import com.hyland.openarch.rest.upload.UploadHandlerCleaner;
import com.hyland.openarch.rest.upload.handler.UploadHandler;
import com.hyland.openarch.runtime.transaction.TransactionHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * Unit tests for {@link UploadHandlerCleaner}, which frees the blob storage of the uploads a request consumed once
 * that request's transaction has committed.
 */
@Import(UploadTestConfiguration.class)
public class UploadHandlerCleanerTest extends SpringRepositoryTest {

    @Autowired
    protected UploadHandler handler;

    @Autowired
    protected UploadHandlerCleaner cleaner;

    @Autowired
    TransientStoreServiceImpl stores;

    @AfterEach
    public void cleanupTransientStore() {
        stores.cleanUpStores();
    }

    @Test
    public void testBlobsAreReleasedOnceTheTransactionCommits() {
        String uploadId = newUpload();
        assertTrue(TransactionHelper.isTransactionActive());

        cleaner.add(uploadId);
        // still whole while the transaction is running: the document it is attached to isn't committed yet
        assertEquals(Set.of(uploadId), cleaner.get());
        assertFalse(handler.getUpload(uploadId).isReleased());

        endTransaction();

        assertTrue(handler.getUpload(uploadId).isReleased());
        assertEquals(Set.of(), cleaner.get());
    }

    @Test
    public void testBlobsSurviveARolledBackTransaction() {
        String uploadId = newUpload();

        cleaner.add(uploadId);
        TransactionHelper.setTransactionRollbackOnly();
        endTransaction();

        // the document was never created, so the upload must stay whole and remain attachable
        assertFalse(handler.getUpload(uploadId).isReleased());
        assertEquals(Set.of(), cleaner.get());
    }

    @Test
    public void testTrackingIsDroppedFromThePooledThread() {
        cleaner.add(newUpload());
        endTransaction();

        // whatever the outcome, nothing is left for the next request running on this thread to release
        assertEquals(Set.of(), cleaner.get());
    }

    @Test
    public void testAttachedUploadIsReadyOnceTheTransactionCommits() {
        Upload upload = newAttachedUpload();
        // not settled while the document may still fail to save
        assertEquals(UploadAttachStatus.PENDING, upload.getAttachStatus());

        endTransaction();

        assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());
        assertEquals("doc-id", upload.getAttachDocId());
    }

    @Test
    public void testAttachedUploadIsInErrorWhenTheTransactionRollsBack() {
        Upload upload = newAttachedUpload();

        TransactionHelper.setTransactionRollbackOnly();
        endTransaction();

        assertEquals(UploadAttachStatus.ERROR, upload.getAttachStatus());
        assertNull(upload.getAttachDocId());
    }

    @Test
    public void testAttachedUploadIsInErrorWhenTheTransactionIsAlreadyRollbackOnly() {
        Upload upload = handler.getUpload(newUpload());

        // marked before the upload is tracked: add() registers nothing for a transaction that is not active
        TransactionHelper.setTransactionRollbackOnly();
        cleaner.add(upload.getId());
        cleaner.attached(upload, "doc-id");

        // reported right away, nothing is left to settle it when the transaction ends
        assertEquals(UploadAttachStatus.ERROR, upload.getAttachStatus());
        assertNull(upload.getAttachDocId());
        endTransaction();
        assertEquals(UploadAttachStatus.ERROR, upload.getAttachStatus());
        assertNull(upload.getAttachDocId());
    }

    @Test
    public void testAttachedUploadIsReadyRightAwayWithoutTransaction() {
        Upload upload = handler.getUpload(newUpload());

        TransactionHelper.commitOrRollbackTransaction();
        try {
            cleaner.add(upload.getId());
            cleaner.attached(upload, "doc-id");

            assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());
            assertEquals("doc-id", upload.getAttachDocId());
        } finally {
            TransactionHelper.startTransaction();
        }
    }

    @Test
    public void testLateRollbackDoesNotOverwriteACommittedAttachment() throws Exception {
        Upload upload = newAttachedUpload();
        endTransaction();
        assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());

        // an overlapping request that resolved the same upload before the first one committed, and rolls back later
        Thread other = new Thread(() -> {
            TransactionHelper.startTransaction();
            cleaner.add(upload.getId());
            cleaner.attached(upload, "other-doc-id");
            TransactionHelper.setTransactionRollbackOnly();
            TransactionHelper.commitOrRollbackTransaction();
        });
        other.start();
        other.join();

        assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());
        assertEquals("doc-id", upload.getAttachDocId());
    }

    @Test
    public void testCommittedAttachmentIsNotRevertedByLaterWrites() {
        Upload upload = newAttachedUpload();
        endTransaction();
        assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());

        // what an overlapping request that fetched the upload before the commit would still write
        upload.markAttachProcessing();
        assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());
        upload.markAttachError();
        assertEquals(UploadAttachStatus.READY, upload.getAttachStatus());
        assertEquals("doc-id", upload.getAttachDocId());
    }

    protected Upload newAttachedUpload() {
        Upload upload = handler.getUpload(newUpload());
        cleaner.add(upload.getId());
        cleaner.attached(upload, "doc-id");
        return upload;
    }

    protected String newUpload() {
        Upload upload = handler.newUpload();
        upload.addBlob(Blobs.createBlob("test content", TEXT_PLAIN, UTF_8, "test.txt"));
        return upload.getId();
    }

    /** Commits or rolls back, then opens a fresh transaction for assertions and teardown. */
    protected void endTransaction() {
        TransactionHelper.commitOrRollbackTransaction();
        TransactionHelper.startTransaction();
    }

}
