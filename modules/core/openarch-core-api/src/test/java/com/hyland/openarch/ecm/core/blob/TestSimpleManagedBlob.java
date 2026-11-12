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

public class TestSimpleManagedBlob {

    @Test
    public void testSetLength() {
        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey("foo:bar");
        SimpleManagedBlob simpleManagedBlob = new SimpleManagedBlob(mock(BlobProvider.class), blobInfo);
        simpleManagedBlob.setLength(5);
        assertEquals(5, simpleManagedBlob.getLength());
    }

    @Test
    public void testProviderBindingPreservesMetadata() throws Exception {
        BlobInfo info = new BlobInfo();
        info.setKey("foo:bar");
        info.setMimeType("text/plain");
        info.setEncoding("UTF-8");
        info.setFilename("content.txt");
        info.setDigest("digest");
        info.setLength(13L);
        assertThrows(NullPointerException.class, () -> new SimpleManagedBlob(null, info));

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
        assertEquals("foo", bound.getProviderId());
        assertEquals(info.getKey(), bound.getKey());
        assertEquals(info.getMimeType(), bound.getMimeType());
        assertEquals(info.getEncoding(), bound.getEncoding());
        assertEquals(info.getFilename(), bound.getFilename());
        assertEquals(info.getDigest(), bound.getDigest());
        assertEquals(info.getLength().longValue(), bound.getLength());
        var changed = bound.withKeyAndDigest("foo:new", "new-digest");
        assertSame(provider, changed.getBlobProvider());
        assertEquals("foo:new", changed.getKey());
        assertEquals("new-digest", changed.getDigest());
        assertEquals("bound content", changed.getString());
    }
}
