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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;

class NativeComputeDigestHelperTest {

    @TempDir
    Path directory;

    @Test
    void downloadsAndHashesInTheInjectedDirectoryAndRemovesItsTemporaryFile() throws Exception {
        var store = store();
        when(store.readBlob(eq("key"), any(Path.class))).thenAnswer(invocation -> {
            Path file = invocation.getArgument(1);
            assertThat(file.getParent()).isEqualTo(directory);
            Files.writeString(file, "digest content");
            return true;
        });
        try (var legacy = mockStatic(Framework.class)) {
            assertThat(helper().computeDigest(store)).isEqualTo(DigestUtils.sha256Hex("digest content"));
            try (var files = Files.list(directory)) {
                assertThat(files).isEmpty();
            }
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void downloadFailureStillRemovesTheTemporaryFile() throws Exception {
        var store = store();
        when(store.readBlob(eq("key"), any(Path.class))).thenThrow(new IOException("download failed"));
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> helper().computeDigest(store)).hasMessage("Failed to download blob")
                    .hasCauseInstanceOf(IOException.class);
            try (var files = Files.list(directory)) {
                assertThat(files).isEmpty();
            }
            legacy.verifyNoInteractions();
        }
    }

    private BlobStore store() {
        var store = mock(BlobStore.class);
        when(store.unwrap()).thenReturn(store);
        when(store.getKeyStrategy()).thenReturn(new KeyStrategyDigest("SHA-256"));
        return store;
    }

    private ComputeDigestHelper helper() {
        var sessions = new CoreSessionAccess(() -> mock(CoreSessionService.class),
                () -> new LoginServiceImpl(name -> () -> name));
        return new ComputeDigestHelper("provider", "key", mock(BlobService.class), mock(RepositoryManager.class),
                sessions, directory);
    }
}
