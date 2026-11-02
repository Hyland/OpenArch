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
package com.hyland.openarch.ecm.core.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.api.Framework;

class NativeFilesystemBlobProviderTest {

    @Test
    void equalNamedProvidersRetainTheirOwnFileRoots(@TempDir Path directory) throws Exception {
        var firstRoot = Files.createDirectory(directory.resolve("first"));
        var secondRoot = Files.createDirectory(directory.resolve("second"));
        var firstFile = Files.writeString(firstRoot.resolve("document.txt"), "first file");
        var secondFile = Files.writeString(secondRoot.resolve("document.txt"), "second file");
        try (var legacy = mockStatic(Framework.class)) {
            var first = new FilesystemBlobProvider(firstRoot);
            var second = new FilesystemBlobProvider(secondRoot);
            first.initialize("files", Map.of());
            second.initialize("files", Map.of());
            var firstInfo = new BlobInfo();
            firstInfo.setKey(firstFile.toString());
            var secondInfo = new BlobInfo();
            secondInfo.setKey(secondFile.toString());
            var firstBlob = first.createBlob(firstInfo);
            var secondBlob = second.createBlob(secondInfo);
            assertThat(firstBlob.getKey()).isEqualTo(secondBlob.getKey());
            assertThat(firstBlob.getString()).isEqualTo("first file");
            assertThat(secondBlob.getString()).isEqualTo("second file");
            assertThat(firstBlob.getFile()).isEqualTo(firstFile.toFile());
            var storedInfo = new BlobInfo();
            storedInfo.setKey(firstBlob.getKey());
            assertThat(first.readBlob(storedInfo).getString()).isEqualTo("first file");
            first.close();
            second.close();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void rejectsConflictingNativeRootConfiguration(@TempDir Path directory) {
        var provider = new FilesystemBlobProvider(directory);
        assertThatThrownBy(() -> provider.initialize("files", Map.of("root", directory.resolve("other").toString())))
                .isInstanceOf(RepositoryException.class)
                .hasMessage("Conflicting configured filesystem roots for files");
    }
}
