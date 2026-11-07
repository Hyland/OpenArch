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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.api.CloseableFile;

class CloseableBlobFileOwnershipTest {

    @TempDir
    Path directory;

    @Test
    void streamedContentIsMaterializedInTheReceivingDirectoryAndDeletedOnClose() throws Exception {
        var blob = new StringBlob("content");
        Path temporary;
        try (var owned = blob.getCloseableFile(".txt", directory)) {
            temporary = owned.getFile().toPath();
            assertThat(temporary.getParent()).isEqualTo(directory);
            assertThat(temporary.getFileName().toString()).endsWith(".txt");
            assertThat(Files.readString(temporary)).isEqualTo("content");
            assertThat(owned.deleteOnClose).isTrue();
        }
        assertThat(temporary).doesNotExist();
    }

    @Test
    void backingFilesAreBorrowedAndExtensionLinksDoNotDeleteTheirTarget() throws Exception {
        var source = Files.writeString(directory.resolve("original.bin"), "content");
        var blob = new FileBlob(source.toFile());
        try (var borrowed = blob.getCloseableFile(null, directory)) {
            assertThat(borrowed.getFile()).isEqualTo(source.toFile());
            assertThat(borrowed.deleteOnClose).isFalse();
        }
        Path temporary;
        try (var owned = blob.getCloseableFile(".txt", directory)) {
            temporary = owned.getFile().toPath();
            assertThat(Files.readString(temporary)).isEqualTo("content");
            assertThat(owned.deleteOnClose).isTrue();
        }
        assertThat(temporary).doesNotExist();
        assertThat(Files.readString(source)).isEqualTo("content");
    }

    @Test
    void failedMaterializationRemovesPartialFilesAndClosesTheInput() throws Exception {
        var failure = new IOException("read failed");
        var closed = new AtomicBoolean();
        var blob = new AbstractBlob() {
            @Override
            public InputStream getStream() {
                return new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw failure;
                    }

                    @Override
                    public void close() {
                        closed.set(true);
                    }
                };
            }
        };
        assertThatThrownBy(() -> blob.getCloseableFile(null, directory)).isSameAs(failure);
        assertThat(closed).isTrue();
        try (var files = Files.list(directory)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void missingDirectoriesAndDeletionFailuresAreExplicit() throws Exception {
        assertThatThrownBy(() -> new StringBlob("content").getCloseableFile(null, null))
                .isInstanceOf(NullPointerException.class).hasMessage("Temporary directory is required");
        var nonEmpty = Files.createDirectory(directory.resolve("non-empty"));
        Files.writeString(nonEmpty.resolve("child"), "content");
        var file = new CloseableFile(nonEmpty.toFile(), true);
        assertThatThrownBy(file::close).isInstanceOf(DirectoryNotEmptyException.class);
    }
}
