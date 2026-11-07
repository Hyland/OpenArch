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
package com.hyland.openarch.common.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TemporaryFileCleanupTest {

    @TempDir
    Path directory;

    @Test
    void deletionAndGcCleanupAreIdempotentAndDoNotDeleteAReusedPath() throws Exception {
        var path = Files.writeString(directory.resolve("temporary"), "content");
        var cleanup = TemporaryFileCleanup.track(this, path);
        cleanup.delete();
        assertThat(path).doesNotExist();
        Files.writeString(path, "replacement");
        cleanup.delete();
        cleanup.run();
        assertThat(path).hasContent("replacement");
    }

    @Test
    void ownershipTransferCancelsDeletionWithoutRemovingTheFile() throws Exception {
        var path = Files.writeString(directory.resolve("temporary"), "content");
        var cleanup = TemporaryFileCleanup.track(this, path);
        cleanup.cancel();
        cleanup.run();
        cleanup.delete();
        assertThat(path).hasContent("content");
    }

    @Test
    void failedExplicitDeletionPreservesTheGcFallback() throws Exception {
        var path = Files.createDirectory(directory.resolve("temporary"));
        var child = Files.writeString(path.resolve("child"), "content");
        var cleanup = TemporaryFileCleanup.track(this, path);
        assertThatThrownBy(cleanup::delete).isInstanceOf(DirectoryNotEmptyException.class);
        Files.delete(child);
        cleanup.run();
        assertThat(path).doesNotExist();
    }
}
