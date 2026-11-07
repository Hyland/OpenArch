/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.TEXT_PLAIN;
import static com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob.UTF_8;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.impl.blob.FileBlob;

public class BlobUtilsTest {

    @TempDir
    Path directory;

    @Test
    void zipUsesTheSuppliedDirectoryAndRetainsUnicodeAndOutputMetadata() throws Exception {
        var blob = Blobs.createBlob("content", "text/plain", "UTF-8", "café.txt");
        var zipped = BlobUtils.zip(blob, " result.zip ", directory, null);
        assertEquals(directory, zipped.getFile().toPath().getParent());
        assertEquals("application/zip", zipped.getMimeType());
        assertEquals("result.zip", zipped.getFilename());
        assertTrue(((FileBlob) zipped).isTemporary());
        try (var zip = new ZipFile(zipped.getFile())) {
            var entry = zip.getEntry("café.txt");
            try (var in = zip.getInputStream(entry)) {
                assertEquals("content", new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void explicitAsciiPolicyAndDuplicateRenamingRetainEntryOrder() throws Exception {
        var blob = Blobs.createBlob("content", "text/plain", "UTF-8", "café.txt");
        var output = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(output)) {
            BlobUtils.zip(List.of(blob, blob), zip, "ascii");
        }
        try (var zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            assertEquals("cafe.txt", zip.getNextEntry().getName());
            assertEquals("renamed_1_cafe.txt", zip.getNextEntry().getName());
            assertNull(zip.getNextEntry());
        }
        var zipped = BlobUtils.zip(blob, " ", directory, "ascii");
        assertEquals("café.txt", zipped.getFilename());
    }

    @Test
    void failedStreamAcquisitionRemovesThePartialArchiveAndPreservesTheFailure() throws Exception {
        var blob = mock(Blob.class);
        when(blob.getFilename()).thenReturn("broken.txt");
        var failure = new IOException("cannot read blob");
        when(blob.getStream()).thenThrow(failure);
        assertEquals(failure, assertThrows(IOException.class, () -> BlobUtils.zip(blob, null, directory, null)));
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void missingInputsFailBeforeCreatingFiles() throws Exception {
        assertThrows(NullPointerException.class, () -> BlobUtils.zip(null, null, directory, null));
        assertThrows(NullPointerException.class, () -> BlobUtils.zip(Blobs.createBlob("content"), null, null, null));
        try (var files = Files.list(directory)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    public void testContentTypeHelpers() {
        // text content types
        assertEquals(TEXT_PLAIN, BlobUtils.getMimeType(TEXT_PLAIN)); // NOSONAR
        assertNull(BlobUtils.getCharset(TEXT_PLAIN));

        assertEquals(TEXT_PLAIN, BlobUtils.getMimeType("text/plain; charset=UTF-8"));
        assertEquals(UTF_8, BlobUtils.getCharset("text/plain; charset=UTF-8")); // NOSONAR

        assertEquals(TEXT_PLAIN, BlobUtils.getMimeType("text/plain ; CHARSET = UTF-8 ; foo=bar"));
        assertEquals(UTF_8, BlobUtils.getCharset("text/plain ; CHARSET = UTF-8 ; foo=bar"));

        // PDF content types
        assertEquals("application/pdf", BlobUtils.getMimeType("application/pdf")); // NOSONAR
        assertNull(BlobUtils.getCharset("application/pdf"));

        assertEquals("application/pdf", BlobUtils.getMimeType("application/pdf; charset=UTF-8"));
        assertEquals(UTF_8, BlobUtils.getCharset("application/pdf; charset=UTF-8"));
    }
}
