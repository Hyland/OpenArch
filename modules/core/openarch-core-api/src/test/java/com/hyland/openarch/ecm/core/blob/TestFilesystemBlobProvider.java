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
package com.hyland.openarch.ecm.core.blob;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TestFilesystemBlobProvider {

    private static final String CONTENT = "hello";

    private static final String CONTENT_SHA256 = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";

    private static final String PROVIDER_ID = "testfs";

    @TempDir
    Path directory;

    protected FilesystemBlobProvider blobProvider;

    protected Path tmpFile;

    protected String tmpFilePath;

    @BeforeEach
    public void setUp() throws IOException {
        tmpFile = Files.writeString(directory.resolve("document.txt"), CONTENT);
        tmpFilePath = tmpFile.toString();
        blobProvider = new FilesystemBlobProvider(directory.getRoot());
        blobProvider.initialize(PROVIDER_ID, Map.of());
    }

    @AfterEach
    public void tearDown() throws IOException {
        blobProvider.close();
    }

    @Test
    public void testSupportsUserUpdate() throws Exception {
        assertFalse(blobProvider.supportsUserUpdate());
        assertFalse(blobProvider.supportsSync());
    }

    @Test
    public void testSupportsUserUpdateOverride() throws Exception {
        var provider = new FilesystemBlobProvider(directory.getRoot());
        provider.initialize(PROVIDER_ID, Map.of("preventUserUpdate", "false"));
        try {
            assertTrue(provider.supportsUserUpdate());
            assertTrue(provider.supportsSync());
        } finally {
            provider.close();
        }
    }

    @Test
    public void testRead() throws IOException {
        String key = PROVIDER_ID + ":" + tmpFilePath;

        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey(key);
        ManagedBlob blob = (ManagedBlob) blobProvider.readBlob(blobInfo);
        assertNotNull(blob);
        assertEquals(key, blob.getKey());
        try (InputStream in = blob.getStream()) {
            assertEquals(CONTENT, IOUtils.toString(in, UTF_8));
        }

        // same with explicit blob
        blobInfo.setKey(tmpFilePath);
        blobInfo.setMimeType("text/plain");
        blob = blobProvider.createBlob(blobInfo);
        assertEquals(key, blob.getKey());
        assertEquals(tmpFile.getFileName().toString(), blob.getFilename());
        assertEquals("text/plain", blob.getMimeType());
        assertEquals(CONTENT.length(), blob.getLength());
        assertEquals(CONTENT_SHA256, blob.getDigest());
        try (InputStream in = blob.getStream()) {
            assertEquals(CONTENT, IOUtils.toString(in, UTF_8));
        }
    }

    @Test
    public void testReadNotFound() throws IOException {
        String path = "/NO_SUCH_FILE_EXISTS";
        assertFalse(Files.exists(Paths.get(path)));
        String key = PROVIDER_ID + ":" + path;

        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey(key);
        ManagedBlob blob = (ManagedBlob) blobProvider.readBlob(blobInfo);
        try (InputStream in = blob.getStream()) {
            fail("Should have raised NoSuchFileException");
        } catch (NoSuchFileException e) {
            assertEquals(path, e.getMessage());
        }
    }

    @Test
    public void testRoot() throws IOException {
        String PROVIDER_ID2 = "testfs2";
        var provider = new FilesystemBlobProvider(directory);
        provider.initialize(PROVIDER_ID2, Map.of());
        try {
            // use relative path under root
            String key = PROVIDER_ID2 + ":" + tmpFile.getFileName().toString();
            BlobInfo blobInfo = new BlobInfo();
            blobInfo.setKey(key);
            ManagedBlob blob = (ManagedBlob) provider.readBlob(blobInfo);
            assertNotNull(blob);
            assertEquals(key, blob.getKey());
            try (InputStream in = blob.getStream()) {
                assertEquals(CONTENT, IOUtils.toString(in, UTF_8));
            }
        } finally {
            provider.close();
        }
    }

    @Test
    public void testIllegalPath() throws IOException {
        String illegalPath = "../foo";

        String PROVIDER_ID2 = "testfs2";
        var provider = new FilesystemBlobProvider(directory);
        provider.initialize(PROVIDER_ID2, Map.of());
        try {
            String key = PROVIDER_ID2 + ":" + illegalPath;
            BlobInfo blobInfo = new BlobInfo();
            blobInfo.setKey(key);
            ManagedBlob blob = (ManagedBlob) provider.readBlob(blobInfo);
            assertNotNull(blob);
            assertEquals(key, blob.getKey());
            try (InputStream in = blob.getStream()) {
                fail("Should have raised FileNotFoundException");
            } catch (FileNotFoundException e) {
                // ok
                assertEquals("Illegal path: ../foo", e.getMessage());
            }
        } finally {
            provider.close();
        }
    }

}
