/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.ecm.core;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.ConcurrentUpdateException;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.PathRef;
import com.hyland.openarch.ecm.core.api.LockHelper;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

/**
 * @since 9.3
 */
public class TestAtomicOperationsOnDocument extends NativeRepositoryTest {

    protected static final int NB_THREADS = 5;

    @Inject
    protected KeyValueService keyValues;

    protected class GetOrCreateDocumentThread implements Runnable {

        protected CountDownLatch latch;

        protected DocumentRef docRef; // ref for existence test

        protected String docName; // name to create

        protected String docId; // returned id

        public GetOrCreateDocumentThread(DocumentRef docRef, String docName) {
            this(docRef, docName, null);
        }

        public GetOrCreateDocumentThread(DocumentRef docRef, String docName, CountDownLatch latch) {
            this.latch = latch;
            this.docRef = docRef;
            this.docName = docName;
        }

        @Override
        public void run() {

            TransactionHelper.runInTransaction(() -> {
                try {
                    CoreSession s = getCoreSession(session.getPrincipal());
                    LockHelper.doAtomically(keyValues.getKeyValueStore(LockHelper.DOCUMENT_LOCK), computeKey(docName), () -> {
                        DocumentModel doc;
                        if (s.exists(docRef)) {
                            doc = s.getDocument(docRef);
                        } else {
                            if (latch != null) {
                                // Simulate a thread that keeps a document locked
                                try {
                                    assertTrue(latch.await(20, TimeUnit.SECONDS), "Other lock contenders did not finish");
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt(); // restore interrupt
                                    throw new RepositoryException(e);
                                }
                            }
                            doc = s.createDocumentModel("/", docName, SYS_FILE);
                            doc.create();
                            s.save();
                        }
                        docId = doc.getId();
                        return null;
                    });
                } catch (ConcurrentUpdateException e) {
                    if (latch != null) {
                        latch.countDown();
                    }
                    throw e;
                }
            });
        }
    }

    // simple one for our use case, they have the same parent, just use the name
    protected String computeKey(String name) {
        return name;
    }

    @Test
    public void testCreateDocument() throws Exception {

        String docName = "file";
        DocumentRef docRef = new PathRef("/" + docName);

        GetOrCreateDocumentThread t = new GetOrCreateDocumentThread(docRef, docName);
        try (var executor = Executors.newSingleThreadExecutor()) {
            executor.submit(t).get(30, TimeUnit.SECONDS);
        }

        TransactionHelper.commitOrRollbackTransaction();
        TransactionHelper.startTransaction();

        assertTrue(session.exists(docRef));

    }

    @Test
    public void testGetDocument() throws Exception {

        String docName = "file";
        DocumentModel doc = session.createDocumentModel("/", docName, SYS_FILE);
        doc.create();
        session.save();
        DocumentRef docRef = doc.getRef();

        TransactionHelper.commitOrRollbackTransaction();
        TransactionHelper.startTransaction();

        assertTrue(session.exists(doc.getRef()));

        GetOrCreateDocumentThread t = new GetOrCreateDocumentThread(docRef, docName);
        try (var executor = Executors.newSingleThreadExecutor()) {
            executor.submit(t).get(30, TimeUnit.SECONDS);
        }

        assertEquals(doc.getId(), t.docId);
        assertTrue(session.exists(docRef));

    }

    @Test
    public void testConcurrentUpdateException() throws Exception {

        String docName = "file";
        DocumentRef docRef = new PathRef("/" + docName);

        CountDownLatch latch = new CountDownLatch(NB_THREADS - 1);
        int failures = 0;
        try (var executor = Executors.newFixedThreadPool(NB_THREADS)) {
            List<Future<?>> operations = new ArrayList<>();
            for (int i = 0; i < NB_THREADS; i++) {
                operations.add(executor.submit(new GetOrCreateDocumentThread(docRef, docName, latch)));
            }
            for (var operation : operations) {
                try {
                    operation.get(30, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    var failure = assertInstanceOf(ConcurrentUpdateException.class, e.getCause());
                    assertEquals("Failed to acquire the lock on key " + computeKey(docName), failure.getMessage());
                    failures++;
                }
            }
        }
        assertEquals(NB_THREADS - 1, failures);
        nextTransaction();
        assertTrue(session.exists(docRef));

    }

}
