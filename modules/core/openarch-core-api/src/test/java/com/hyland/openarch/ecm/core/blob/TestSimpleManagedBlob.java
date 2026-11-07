/*
 * (C) Copyright 2022-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.api.RepositoryException;

public class TestSimpleManagedBlob {

    @Test
    public void testBlobProviderIdFromKey() {
        final String KEY = "foobar";
        assertThrows(IllegalArgumentException.class, () -> SimpleManagedBlob.blobProviderIdFromKey(KEY));
    }

    @Test
    public void testSetLength() {
        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey("foo:bar");
        SimpleManagedBlob simpleManagedBlob = new SimpleManagedBlob(blobInfo);
        simpleManagedBlob.setLength(5);
        assertEquals(5, simpleManagedBlob.getLength());
    }

    @Test
    public void testDetachedMetadataRequiresExplicitBindingAndPreservesMetadata() throws Exception {
        BlobInfo info = new BlobInfo();
        info.setKey("foo:bar");
        info.setMimeType("text/plain");
        info.setEncoding("UTF-8");
        info.setFilename("content.txt");
        info.setDigest("digest");
        info.setLength(13L);
        var metadata = new SimpleManagedBlob(info);
        assertThrows(RepositoryException.class, metadata::getStream);
        assertThrows(RepositoryException.class, metadata::getFile);
        assertThrows(NullPointerException.class, () -> new SimpleManagedBlob((BlobProvider) null, info));

        var provider = mock(BlobProvider.class);
        when(provider.getBlobProviderId()).thenReturn("foo");
        var file = new File("content.txt");
        when(provider.getStream(any(ManagedBlob.class)))
                .thenAnswer(invocation -> new ByteArrayInputStream("bound content".getBytes(StandardCharsets.UTF_8)));
        when(provider.getFile(any(ManagedBlob.class))).thenReturn(file);
        var bound = new SimpleManagedBlob(provider, info);
        assertSame(provider, bound.getBlobProvider());
        assertEquals("bound content", bound.getString());
        assertSame(file, bound.getFile());
        assertEquals(metadata.getProviderId(), bound.getProviderId());
        assertEquals(metadata.getKey(), bound.getKey());
        assertEquals(metadata.getMimeType(), bound.getMimeType());
        assertEquals(metadata.getEncoding(), bound.getEncoding());
        assertEquals(metadata.getFilename(), bound.getFilename());
        assertEquals(metadata.getDigest(), bound.getDigest());
        assertEquals(metadata.getLength(), bound.getLength());
        assertThrows(RepositoryException.class, metadata::getStream);
        var changed = bound.withKeyAndDigest("foo:new", "new-digest");
        assertSame(provider, changed.getBlobProvider());
        assertEquals("foo:new", changed.getKey());
        assertEquals("new-digest", changed.getDigest());
        assertEquals("bound content", changed.getString());
    }
}
