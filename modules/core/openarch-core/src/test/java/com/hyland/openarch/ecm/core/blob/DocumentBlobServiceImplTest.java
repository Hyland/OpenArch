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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.IOException;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.ecm.core.blob.binary.BlobKeySlot;

/**
 * Unit tests for the blob-provider resolution logic of {@link DocumentBlobServiceImpl}.
 */
class DocumentBlobServiceImplTest {

    @Test
    void usesConfiguredTimeoutForTheGarbageCollectionTransaction() {
        var defaults = BlobGCOptions.DEFAULT;
        var options = new BlobGCOptions(defaults.slotPrefixLength(), defaults.disk(), defaults.diskMaxMemory(),
                defaults.diskMaxTmpFiles(), 172_800);
        var service = new DocumentBlobServiceImpl(mock(BlobService.class), mock(BlobDispatcher.class),
                () -> mock(RepositoryService.class), RetentionAccessPolicy.DEFAULT, options) {
            @Override
            protected <R> R runInTransaction(Supplier<R> supplier, int timeout) {
                assertEquals(172_800, timeout);
                return null;
            }
        };
        service.garbageCollectBinaries(true, BlobKeySlot.ALL);
    }

    @Test
    void repeatedLifecycleCallsRestoreTheConfiguredDispatcher() {
        var dispatcher = mock(BlobDispatcher.class);
        var service = service(null, dispatcher);
        service.start();
        assertSame(dispatcher, service.getBlobDispatcher());
        service.stop();
        service.stop();
        assertNull(service.getBlobDispatcher());
        service.start();
        assertSame(dispatcher, service.getBlobDispatcher());
        service.stop();
    }

    @Test
    void readBlobReturnsNullWhenKeyIsNull() throws IOException {
        BlobInfo blobInfo = new BlobInfo(); // key is null
        InternalDocument doc = mock(InternalDocument.class);
        when(doc.getRepositoryName()).thenReturn("repo");

        assertNull(service(null, null).readBlob(blobInfo, doc, "file"));
    }

    @Test
    void readBlobThrowsWhenNoProviderForUnprefixedKey() {
        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey("plainkey"); // no colon -> resolved through the dispatcher
        InternalDocument doc = mock(InternalDocument.class);
        when(doc.getRepositoryName()).thenReturn("repo");
        BlobDispatcher dispatcher = mock(BlobDispatcher.class);
        when(dispatcher.getBlobProvider("repo")).thenReturn("p");
        BlobService blobService = mock(BlobService.class);
        when(blobService.getBlobProvider("p")).thenReturn(null);

        assertThrows(RepositoryException.class, () -> service(blobService, dispatcher).readBlob(blobInfo, doc, "file"));
    }

    @Test
    void readBlobDelegatesToProviderForPrefixedKey() throws IOException {
        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey("p:abc"); // prefix "p" identifies the provider directly
        InternalDocument doc = mock(InternalDocument.class);
        when(doc.getRepositoryName()).thenReturn("repo");
        Blob blob = mock(Blob.class);

        BlobService blobService = mock(BlobService.class);
        BlobProvider blobProvider = mock(BlobProvider.class);
        when(blobService.getBlobProvider("p")).thenReturn(blobProvider);
        when(blobProvider.readBlob(any(BlobInfoContext.class))).thenReturn(blob);

        assertSame(blob, service(blobService, null).readBlob(blobInfo, doc, "file"));
    }

    @Test
    void getDocumentBlobProviderReturnsProviderWhenDocumentAware() {
        Blob blob = mock(Blob.class);

        BlobService blobService = mock(BlobService.class);
        // a provider that is also document-aware
        BlobProvider documentBlobProvider = mock(BlobProvider.class,
                withSettings().extraInterfaces(DocumentBlobProvider.class));
        when(blobService.getBlobProvider(blob)).thenReturn(documentBlobProvider);

        assertSame(documentBlobProvider, service(blobService, null).getDocumentBlobProvider(blob));
    }

    @Test
    void getDocumentBlobProviderReturnsNullForPlainProvider() {
        Blob blob = mock(Blob.class);

        BlobService blobService = mock(BlobService.class);
        when(blobService.getBlobProvider(blob)).thenReturn(mock(BlobProvider.class));

        assertNull(service(blobService, null).getDocumentBlobProvider(blob));
    }

    private static DocumentBlobServiceImpl service(BlobService blobService, BlobDispatcher dispatcher) {
        DocumentBlobServiceImpl service = new DocumentBlobServiceImpl(
                blobService == null ? mock(BlobService.class) : blobService,
                dispatcher == null ? mock(BlobDispatcher.class) : dispatcher,
                () -> mock(RepositoryService.class), RetentionAccessPolicy.DEFAULT);
        service.start();
        return service;
    }
}
