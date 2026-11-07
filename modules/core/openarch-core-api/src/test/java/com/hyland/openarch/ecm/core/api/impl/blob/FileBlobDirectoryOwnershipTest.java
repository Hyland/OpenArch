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
package com.hyland.openarch.ecm.core.api.impl.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.api.Blobs;

class FileBlobDirectoryOwnershipTest {

    @TempDir
    Path directory;

    @Test
    void streamFactoryRetainsContentMetadataAndClosesItsInputInTheReceivingDirectory() throws Exception {
        var closed = new AtomicBoolean();
        var input = new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
        var blob = (FileBlob) Blobs.createBlob(input, "text/plain", "UTF-8", directory.toFile());
        assertThat(closed).isTrue();
        assertThat(blob.isTemporary()).isTrue();
        assertThat(blob.getFile().toPath().getParent()).isEqualTo(directory);
        assertThat(blob.getFilename()).isEqualTo(blob.getFile().getName());
        assertThat(blob.getMimeType()).isEqualTo("text/plain");
        assertThat(blob.getEncoding()).isEqualTo("UTF-8");
        assertThat(blob.getString()).isEqualTo("content");
    }

    @Test
    void emptyFileFactoryPreservesExactSuffixAndRequiresItsReceivingDirectory() throws Exception {
        var blob = (FileBlob) Blobs.createBlobWithExtension(".parquet", directory);
        assertThat(blob.isTemporary()).isTrue();
        assertThat(blob.getLength()).isZero();
        assertThat(blob.getFile().toPath().getParent()).isEqualTo(directory);
        assertThat(blob.getFilename()).endsWith(".parquet");
        assertThat(Blobs.createBlobWithExtension(null, directory).getFilename()).endsWith(".tmp");
        assertThatNullPointerException().isThrownBy(() -> Blobs.createBlobWithExtension(".tmp", null));
        assertThatNullPointerException().isThrownBy(
                () -> Blobs.createBlob(new ByteArrayInputStream(new byte[0]), null, null, null));
    }

    @Test
    void failedCopyCleansThePartialFileClosesTheInputAndPreservesSuppressedCloseFailure() throws Exception {
        var failure = new IOException("copy failure");
        var closeFailure = new IOException("close failure");
        var input = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }

            @Override
            public void close() throws IOException {
                throw closeFailure;
            }
        };
        assertThatExceptionOfType(IOException.class)
                .isThrownBy(() -> new FileBlob(input, null, null, directory.toFile()))
                .isSameAs(failure).satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(closeFailure));
        try (var files = Files.list(directory)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void inputClosureFailureDoesNotLeaveASuccessShapedBlobOrAnOrphanFile() throws Exception {
        var failure = new IOException("close failure");
        var input = new ByteArrayInputStream(new byte[] { 1 }) {
            @Override
            public void close() throws IOException {
                throw failure;
            }
        };
        assertThatExceptionOfType(IOException.class)
                .isThrownBy(() -> FileBlob.fromStream(input, directory)).isSameAs(failure);
        try (var files = Files.list(directory)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void failedFileCreationStillClosesTheSuppliedInput() {
        var closed = new AtomicBoolean();
        var input = new ByteArrayInputStream(new byte[] { 1 }) {
            @Override
            public void close() {
                closed.set(true);
            }
        };
        assertThatExceptionOfType(IOException.class)
                .isThrownBy(() -> FileBlob.fromStream(input, directory.resolve("missing")));
        assertThat(closed).isTrue();
    }

    @Test
    void movingATemporaryBlobTransfersOwnershipWithoutDeletingTheDestination() throws Exception {
        var source = Files.createDirectory(directory.resolve("source"));
        var destination = directory.resolve("destination.bin");
        var blob = FileBlob.fromStream(new ByteArrayInputStream(new byte[] { 1, 2, 3 }), source);
        blob.moveTo(destination.toFile());
        assertThat(blob.isTemporary()).isFalse();
        assertThat(blob.getFile().toPath()).isEqualTo(destination);
        try (var files = Files.list(source)) {
            assertThat(files).isEmpty();
        }
        Files.delete(source);
        assertThat(Files.readAllBytes(destination)).containsExactly(1, 2, 3);
        assertThatExceptionOfType(IOException.class)
                .isThrownBy(() -> blob.moveTo(directory.resolve("second.bin").toFile()));
    }
}
