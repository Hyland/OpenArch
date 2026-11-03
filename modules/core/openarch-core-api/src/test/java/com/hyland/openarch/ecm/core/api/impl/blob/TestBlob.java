/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.ecm.core.api.impl.blob;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mockStatic;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.Arrays;
import java.util.Random;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.runtime.api.Framework;

/**
 * @author <a href="mailto:bs@nuxeo.com">Bogdan Stefanescu</a>
 * @author <a href="mailto:sf@nuxeo.com">Stefane Fermigier</a>
 */
public class TestBlob {

    @TempDir
    Path temporary;

    private MockedStatic<Framework> legacy;

    private URL url;

    private int length;

    private byte[] blobContent;

    @BeforeEach
    public void setUp() throws Exception {
        legacy = mockStatic(Framework.class);
        url = Thread.currentThread().getContextClassLoader().getResource("test.blob");
        File file = new File(url.toURI());
        length = (int) file.length();
        blobContent = new byte[length];
        try (InputStream is = new FileInputStream(file)) {
            int bytesRead = is.read(blobContent);
            assertTrue(bytesRead > 0);
        }
    }

    @AfterEach
    void verifyNoRuntimeFileTracking() {
        try {
            legacy.verifyNoInteractions();
        } finally {
            legacy.close();
        }
    }

    private void checkFileBlob(Blob blob) throws Exception {
        assertNull(blob.getMimeType());
        assertNull(blob.getEncoding());
        assertEquals(length, blob.getLength());

        String s1 = blob.getString();
        String s2 = blob.getString();
        assertEquals(s1, s2);
        s1 = null;
        s2 = null;

        byte[] blobContent2 = blob.getByteArray();
        assertEquals(blobContent.length, blobContent2.length);
        assertTrue(Arrays.equals(blobContent, blobContent2));
    }

    @Test
    public void testFileBlobFromFile() throws Exception {
        Blob blob = Blobs.createBlob(new File(url.toURI()));
        checkFileBlob(blob);
    }

    @Test
    public void testFileBlobFromStream() throws Exception {
        try (InputStream in = new FileInputStream(new File(url.toURI()))) {
            Blob blob = FileBlob.fromStream(in, temporary);
            checkFileBlob(blob);
        }
    }

    @Test
    void streamFactoryClosesItsInputAndUsesTheOwnedDirectory() throws Exception {
        var closed = new AtomicBoolean();
        var input = new ByteArrayInputStream(blobContent) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
        var blob = FileBlob.fromStream(input, temporary);
        assertTrue(closed.get());
        assertEquals(temporary, blob.getFile().toPath().getParent());
        checkFileBlob(blob);
    }

    @Test
    void streamFactoryClosesInputAndRemovesAPartialFileOnFailure() throws Exception {
        var failure = new IOException("Cannot read input");
        var closed = new AtomicBoolean();
        var input = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }

            @Override
            public void close() {
                closed.set(true);
            }
        };
        assertSame(failure, assertThrows(IOException.class, () -> FileBlob.fromStream(input, temporary)));
        assertTrue(closed.get());
        try (var files = Files.list(temporary)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void streamFactoryRemovesTheFileWhenClosingTheInputFails() throws Exception {
        var failure = new IOException("Cannot close input");
        var input = new ByteArrayInputStream(blobContent) {
            @Override
            public void close() throws IOException {
                throw failure;
            }
        };
        assertSame(failure, assertThrows(IOException.class, () -> FileBlob.fromStream(input, temporary)));
        try (var files = Files.list(temporary)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void streamFactoryClosesInputWhenFileCreationFails() {
        var closed = new AtomicBoolean();
        var input = new ByteArrayInputStream(blobContent) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
        assertThrows(IOException.class, () -> FileBlob.fromStream(input, temporary.resolve("missing")));
        assertTrue(closed.get());
    }

    @Test
    public void testStreamingFromString() throws Exception {
        String nonAsciiString = "String with non ASCII chars: \u00e9";
        Blob blob = new StringBlob(nonAsciiString);
        assertEquals(nonAsciiString, blob.getString());
        assertEquals(blob.getByteArray().length, blob.getLength());
        assertArrayEquals(nonAsciiString.getBytes("utf-8"), blob.getByteArray());
    }

    @Test
    public void testStringBlob() throws Exception {
        // Use random string for this test.
        StringBuilder sb = new StringBuilder();
        Random rand = new Random();
        for (int i = 0; i < 1000000; i++) {
            sb.append((char) rand.nextInt());
        }
        String s = sb.toString();

        Blob blob = new StringBlob(s);

        assertEquals("text/plain", blob.getMimeType());
        assertEquals("UTF-8", blob.getEncoding());
        assertEquals(1000000, blob.getString().length());

        String s1 = blob.getString();
        assertEquals(s, s1);

        String s2 = blob.getString();
        assertEquals(s1, s2);
        s1 = null;
        s2 = null;

        byte[] blobContent2 = blob.getByteArray();
        byte[] blobContent3 = blob.getByteArray();
        assertTrue(Arrays.equals(blobContent3, blobContent2));
    }

    @Test
    public void testStringBlobLength() throws Exception {
        Blob blob = new StringBlob("\u00e9");
        assertEquals("UTF-8", blob.getEncoding());
        assertEquals(2, blob.getLength());
    }

    @Test
    public void testByteArrayBlob() throws Exception {
        Blob blob = new ByteArrayBlob(blobContent);

        assertNull(blob.getMimeType());
        assertNull(blob.getEncoding());
        assertEquals(length, blob.getLength());

        String s1 = blob.getString();
        String s2 = blob.getString();
        assertEquals(s1, s2);
        s1 = null;
        s2 = null;

        byte[] blobContent2 = blob.getByteArray();
        assertEquals(blobContent.length, blobContent2.length);
        assertTrue(Arrays.equals(blobContent, blobContent2));
    }

}
