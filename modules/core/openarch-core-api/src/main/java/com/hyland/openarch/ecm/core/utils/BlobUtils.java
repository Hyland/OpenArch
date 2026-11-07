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
package com.hyland.openarch.ecm.core.utils;

import static org.apache.commons.lang3.StringUtils.isBlank;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipOutputStream;

import org.apache.http.HeaderElement;
import org.apache.http.NameValuePair;
import org.apache.http.message.BasicHeaderValueParser;
import com.hyland.openarch.common.utils.StringUtils;
import com.hyland.openarch.common.utils.ZipUtils;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.FileBlob;

/**
 * Blob utility methods.
 *
 * @since 9.3
 */
public class BlobUtils {

    public enum ZIP_ENTRY_ENCODING_OPTIONS {
        ascii
    }

    public static final String ZIP_ENTRY_ENCODING_PROPERTY = "zip.entry.encoding";

    protected static String escapeEntryPath(String path, String zipEntryEncoding) {
        if (zipEntryEncoding != null && zipEntryEncoding.equals(ZIP_ENTRY_ENCODING_OPTIONS.ascii.toString())) {
            return StringUtils.toAscii(path, true);
        }
        return path;
    }

    protected static String getFileName(Blob blob, String zipEntryEncoding) {
        String entry = blob.getFilename();
        if (entry == null) {
            entry = "Unknown_" + System.identityHashCode(blob);
        }
        return escapeEntryPath(entry, zipEntryEncoding);
    }

    /**
     * Zip the given blob.
     *
     * @param blob the blob
     * @param filename if no filename is given, the blob's filename will be used
     * @param directory the caller-owned temporary directory; its owner is responsible for successful output cleanup
     * @param zipEntryEncoding the entry encoding policy, {@code ascii} for transliteration or {@code null} for Unicode
     * @return a zip containing the blob
     */
    public static Blob zip(Blob blob, String filename, Path directory, String zipEntryEncoding) throws IOException {
        Objects.requireNonNull(blob, "Blob is required");
        Objects.requireNonNull(directory, "Temporary directory is required");
        if (filename == null || (filename = filename.trim()).length() == 0) { // NOSONAR (readable and condition in one
                                                                              // if statement)
            filename = blob.getFilename();
        }
        Path file = Files.createTempFile(directory, "nxops-createzip-", ".tmp");
        try (var out = new ZipOutputStream(Files.newOutputStream(file))) {
            zip(blob, out, zipEntryEncoding);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        var result = new FileBlob(file.toFile(), true);
        result.setMimeType("application/zip");
        if (filename != null) {
            result.setFilename(filename);
        }
        return result;
    }

    protected static void zip(Blob blob, ZipOutputStream out, String zipEntryEncoding) throws IOException {
        String entry = getFileName(blob, zipEntryEncoding);
        try (InputStream in = blob.getStream()) {
            ZipUtils.zip(entry, in, out);
        }
    }

    protected static void zip(List<Blob> blobs, ZipOutputStream out, String zipEntryEncoding) throws IOException {
        // use a set to avoid zipping entries with same names
        Collection<String> names = new HashSet<>();
        int cnt = 1;
        for (Blob blob : blobs) {
            String entry = getFileName(blob, zipEntryEncoding);
            if (!names.add(entry)) {
                entry = "renamed_" + (cnt++) + "_" + entry;
            }
            try (InputStream in = blob.getStream()) {
                ZipUtils.zip(entry, in, out);
            }
        }
    }

    public static String getMimeType(String contentType) {
        Objects.requireNonNull(contentType);
        HeaderElement headerElement = BasicHeaderValueParser.parseHeaderElement(contentType, null);
        return headerElement.getName();
    }

    public static String getCharset(String contentType) {
        Objects.requireNonNull(contentType);
        HeaderElement headerElement = BasicHeaderValueParser.parseHeaderElement(contentType, null);
        String encoding = null;
        for (NameValuePair param : headerElement.getParameters()) {
            if (param.getName().equalsIgnoreCase("charset")) {
                String s = param.getValue();
                if (!isBlank(s)) {
                    encoding = s;
                }
                break;
            }
        }
        return encoding;
    }

    /** Returns a random string suitable as a key. */
    public static String randomString() {
        StringBuilder sb = new StringBuilder(21);
        sb.append(randomLong());
        sb.append("-0"); // so that it cannot be confused with a digest
        return sb.toString();
    }

    /** Returns a random positive long. */
    protected static long randomLong() {
        long value;
        do {
            value = ThreadLocalRandom.current().nextLong(); // NOSONAR (doesn't need cryptographic strength)
        } while (value == Long.MIN_VALUE);
        if (value < 0) {
            value = -value;
        }
        return value;
    }
}
