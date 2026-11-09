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
package com.hyland.openarch.ecm.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.io.IOException;
import java.util.Map;
import java.nio.file.Path;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.blob.DocumentBlobService;
import com.hyland.openarch.ecm.core.blob.ManagedBlob;
import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;
import com.hyland.openarch.ecm.core.blob.binary.BinaryManagerStatus;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;

@ContextConfiguration(classes = TestBlobGCSharedStorage.SharedStorageConfiguration.class)
public class TestBlobGCSharedStorage extends SpringRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    @Import(RepositoryValueModelTestConfiguration.class)
    static class SharedStorageConfiguration {
        @Bean
        BlobProviderConfiguration firstProvider(BlobStoreServices stores,
                @Value("${nuxeo.binarystores.root}") Path directory) {
            return new BlobProviderConfiguration("first", () -> new LocalBlobProvider(stores, directory),
                    Map.of("path", "shared"));
        }

        @Bean
        BlobProviderConfiguration secondProvider(BlobStoreServices stores,
                @Value("${nuxeo.binarystores.root}") Path directory) {
            return new BlobProviderConfiguration("second", () -> new LocalBlobProvider(stores, directory),
                    Map.of("path", "shared"));
        }

        @Bean
        BlobDispatcherRule firstRule() {
            return new BlobDispatcherRule("mydc_source=first", "first");
        }

        @Bean
        BlobDispatcherRule secondRule() {
            return new BlobDispatcherRule("mydc_source=second", "second");
        }

        @Bean
        BlobDispatcherRule defaultRule() {
            return new BlobDispatcherRule("default", "test");
        }
    }

    protected static final String CONTENT1 = "hello world";

    protected static final String CONTENT2 = "bonjour le monde";

    @Inject
    protected DocumentBlobService documentBlobService;

    @Test
    public void testGCSharedStorage() throws IOException {
        DocumentModel doc1 = session.createDocumentModel("/", "doc1", SYS_FILE);
        doc1.setPropertyValue("mydc_source", "first");
        doc1.setPropertyValue(SYSFILE_BLOB, Blobs.createBlob(CONTENT1));
        doc1.create();
        DocumentModel doc2 = session.createDocumentModel("/", "doc2", SYS_FILE);
        doc2.setPropertyValue("mydc_source", "second");
        doc2.setPropertyValue(SYSFILE_BLOB, Blobs.createBlob(CONTENT2));
        doc2.create();
        session.save();

        // check that the two blobs were dispatched to different blob providers
        ManagedBlob blob1 = (ManagedBlob) doc1.getPropertyValue(SYSFILE_BLOB);
        ManagedBlob blob2 = (ManagedBlob) doc2.getPropertyValue(SYSFILE_BLOB);
        assertTrue(blob1.getKey().startsWith("first:"), blob1.getKey());
        assertTrue(blob2.getKey().startsWith("second:"), blob2.getKey());

        // check that when the GC runs it detects the shared storage and does nothing at all
        sleepBeforeGC();
        BinaryManagerStatus status = documentBlobService.garbageCollectBinaries(true);
        assertEquals(0, status.getNumBinaries()); // GC skipped entirely
        assertEquals(0, status.getNumBinariesGC()); // nothing deleted

        // check that the blobs are still here
        blob1 = (ManagedBlob) doc1.getPropertyValue(SYSFILE_BLOB);
        assertEquals(CONTENT1, blob1.getString());
        blob2 = (ManagedBlob) doc2.getPropertyValue(SYSFILE_BLOB);
        assertEquals(CONTENT2, blob2.getString());
    }

    // sleep before GC to pass its time threshold
    protected void sleepBeforeGC() {
        try {
            Thread.sleep(3_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RepositoryException(e);
        }
    }

}
