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
import static org.mockito.Mockito.mockStatic;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.api.CloseableFile;
import com.hyland.openarch.ecm.core.utils.BlobUtils;

class TemporaryBlobCleanupTest {

    @TempDir
    Path directory;

    @FunctionalInterface
    interface Factory {
        FileBlob create() throws Exception;
    }

    record Abandoned(String path, WeakReference<File> marker) {
    }

    @Test
    void allTemporaryFactoriesDeleteAbandonedFiles() throws Exception {
        List<Factory> factories = List.of(
                () -> FileBlob.fromStream(input(), directory),
                () -> new FileBlob(input(), "text/plain", "UTF-8", directory.toFile()),
                () -> new FileBlob(".tmp", directory),
                () -> new FileBlob(Files.createTempFile(directory, "explicit-", ".tmp").toFile(), true),
                () -> (FileBlob) BlobUtils.zip(new StringBlob("content"), "content.zip", directory, null));
        for (var factory : factories) {
            var abandoned = abandon(factory);
            await(() -> abandoned.marker().refersTo(null) && !Files.exists(Path.of(abandoned.path())));
        }
    }

    private Abandoned abandon(Factory factory) throws Exception {
        var blob = factory.create();
        assertThat(blob.isTemporary()).isTrue();
        assertThat(blob.getFile()).exists();
        return new Abandoned(blob.getFile().toString(), new WeakReference<>(blob.getFile()));
    }

    @Test
    void retainingTheBackingFileKeepsItAliveAfterTheBlobIsAbandoned() throws Exception {
        File file = retainedFile();
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat(file).exists();
        assertThat(Files.readString(file.toPath())).isEqualTo("content");
        Reference.reachabilityFence(file);
    }

    private File retainedFile() throws Exception {
        return FileBlob.fromStream(input(), directory).getFile();
    }

    @Test
    void closeableMaterializationsAndExtensionLinksAreCleanedUpWhenAbandoned() throws Exception {
        var source = Files.writeString(directory.resolve("source.bin"), "content");
        var borrowed = new FileBlob(source.toFile());
        var abandoned = abandonCloseable(new StringBlob("content"));
        await(() -> !Files.exists(Path.of(abandoned.path())));
        var link = abandonCloseable(borrowed);
        await(() -> !Files.exists(Path.of(link.path())));
        assertThat(source).hasContent("content");
        assertThat(borrowed.isTemporary()).isFalse();
    }

    private Abandoned abandonCloseable(AbstractBlob blob) throws Exception {
        var wrapper = blob.getCloseableFile(".txt", directory);
        assertThat(wrapper.deleteOnClose).isTrue();
        return new Abandoned(wrapper.file.toString(), new WeakReference<>(wrapper.file));
    }

    @Test
    void explicitCloseCancelsGcDeletionOfAReusedPath() throws Exception {
        var abandoned = closeAndReplace();
        await(() -> abandoned.marker().refersTo(null));
        Thread.sleep(100);
        assertThat(Path.of(abandoned.path())).hasContent("replacement");
    }

    private Abandoned closeAndReplace() throws Exception {
        var wrapper = new StringBlob("content").getCloseableFile(".txt", directory);
        var abandoned = new Abandoned(wrapper.file.toString(), new WeakReference<>(wrapper.file));
        wrapper.close();
        Files.writeString(wrapper.file.toPath(), "replacement");
        wrapper.close();
        assertThat(wrapper.file).exists();
        return abandoned;
    }

    @Test
    void moveTransfersOwnershipAndCancelsCleanupOfBothDestinationAndReusedSourcePath() throws Exception {
        var abandoned = moveAndReplace();
        await(() -> abandoned.marker().refersTo(null));
        Thread.sleep(100);
        assertThat(Path.of(abandoned.path())).hasContent("replacement");
        assertThat(directory.resolve("destination.bin")).hasContent("content");
    }

    private Abandoned moveAndReplace() throws Exception {
        var blob = FileBlob.fromStream(input(), directory);
        var source = new Abandoned(blob.getFile().toString(), new WeakReference<>(blob.getFile()));
        blob.moveTo(directory.resolve("destination.bin").toFile());
        assertThat(blob.isTemporary()).isFalse();
        Files.writeString(Path.of(source.path()), "replacement");
        return source;
    }

    @Test
    void copyAndRenameFallbackAlsoTransfersOwnershipAndCancelsSourceCleanup() throws Exception {
        var abandoned = moveWithFallback();
        await(() -> abandoned.marker().refersTo(null));
        Thread.sleep(100);
        assertThat(Path.of(abandoned.path())).hasContent("replacement");
        assertThat(directory.resolve("destination.bin")).hasContent("content");
    }

    private Abandoned moveWithFallback() throws Exception {
        var blob = FileBlob.fromStream(input(), directory);
        File sourceFile = blob.getFile();
        Path source = sourceFile.toPath();
        Path destination = directory.resolve("destination.bin");
        try (var files = mockStatic(Files.class, invocation -> {
            if (invocation.getMethod().getName().equals("move")
                    && source.equals(invocation.getArgument(0)) && destination.equals(invocation.getArgument(1))) {
                throw new AtomicMoveNotSupportedException(source.toString(), destination.toString(),
                        "different filesystems");
            }
            return invocation.callRealMethod();
        })) {
            blob.moveTo(destination.toFile());
        }
        assertThat(blob.isTemporary()).isFalse();
        assertThat(blob.getFile().toPath()).isEqualTo(destination);
        assertThat(source).doesNotExist();
        Files.writeString(source, "replacement");
        return new Abandoned(sourceFile.toString(), new WeakReference<>(sourceFile));
    }

    @Test
    void failedMoveKeepsTheTemporaryFlagAndGcOwnership() throws Exception {
        var abandoned = failMove();
        await(() -> abandoned.marker().refersTo(null) && !Files.exists(Path.of(abandoned.path())));
    }

    private Abandoned failMove() throws Exception {
        var blob = FileBlob.fromStream(input(), directory);
        var destination = Files.createDirectory(directory.resolve("occupied"));
        Files.writeString(destination.resolve("child"), "content");
        assertThatThrownBy(() -> blob.moveTo(destination.toFile())).isInstanceOf(IOException.class);
        assertThat(blob.isTemporary()).isTrue();
        assertThat(blob.getString()).isEqualTo("content");
        return new Abandoned(blob.getFile().toString(), new WeakReference<>(blob.getFile()));
    }

    @Test
    void ordinaryFileBlobsAndBorrowedCloseableFilesNeverDeleteTheirBackingFiles() throws Exception {
        String path = borrowAndAbandon();
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat(Path.of(path)).hasContent("content");
    }

    private String borrowAndAbandon() throws Exception {
        File file = Files.writeString(directory.resolve("borrowed.bin"), "content").toFile();
        var blob = new FileBlob(file, false);
        assertThat(blob.isTemporary()).isFalse();
        try (var wrapper = new CloseableFile(file, false)) {
            assertThat(wrapper.deleteOnClose).isFalse();
        }
        return file.toString();
    }

    private static ByteArrayInputStream input() {
        return new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8));
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat(condition.getAsBoolean()).as("GC cleanup within ten seconds").isTrue();
    }
}
