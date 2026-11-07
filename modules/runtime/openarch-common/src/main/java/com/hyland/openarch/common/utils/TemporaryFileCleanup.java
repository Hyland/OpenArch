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

import java.io.IOException;
import java.lang.ref.Cleaner;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** GC fallback for owned temporary files, cancellable after explicit deletion or ownership transfer. */
public final class TemporaryFileCleanup implements Runnable {

    private static final Logger log = LogManager.getLogger(TemporaryFileCleanup.class);

    private static final Cleaner CLEANER = Cleaner.create();

    // Do not retain the File or Path used as the cleanup marker.
    private String path;

    private TemporaryFileCleanup(Path path) {
        this.path = path.toAbsolutePath().toString();
    }

    public static TemporaryFileCleanup track(Object marker, Path path) {
        var cleanup = new TemporaryFileCleanup(path);
        CLEANER.register(marker, cleanup);
        return cleanup;
    }

    public synchronized void delete() throws IOException {
        if (path != null) {
            Files.deleteIfExists(Path.of(path));
            path = null;
        }
    }

    public synchronized void cancel() {
        path = null;
    }

    @Override
    public synchronized void run() {
        try {
            delete();
        } catch (IOException e) {
            log.warn("Cannot delete temporary file {}", path, e);
        }
    }
}
