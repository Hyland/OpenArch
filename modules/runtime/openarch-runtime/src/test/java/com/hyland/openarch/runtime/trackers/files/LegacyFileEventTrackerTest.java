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
package com.hyland.openarch.runtime.trackers.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.services.event.EventService;
import com.hyland.openarch.runtime.trackers.concurrent.ThreadEvent;

class LegacyFileEventTrackerTest {

    @TempDir
    Path directory;

    @Test
    void startupFilesAreDeletedWhenApplicationStartsWithoutGlobalAcquisition() throws Exception {
        var events = new EventService();
        var path = Files.createTempFile(directory, "startup", ".tmp");
        try (var framework = mockStatic(Framework.class);
                var files = new LegacyFileEventTracker(events, false)) {
            files.activate();
            files.activate();
            events.sendEvent(FileEvent.onFile(this, path.toFile(), this));
            assertTrue(Files.exists(path));
            files.start();
            files.start();
            assertFalse(Files.exists(path));
            framework.verifyNoInteractions();
        }
    }

    @Test
    void threadFilesAreDeletedOnLeaveAndLongRunningThreadsAlsoUseGc() throws Exception {
        var events = new EventService();
        try (var files = new LegacyFileEventTracker(events, true)) {
            files.activate();
            files.start();
            for (boolean longRunning : new boolean[] { false, true }) {
                var path = Files.createTempFile(directory, "thread", ".tmp");
                events.sendEvent(ThreadEvent.onEnter(this, longRunning));
                events.sendEvent(FileEvent.onFile(this, path.toFile(), this));
                assertEquals(longRunning ? 1 : 0, files.gc.delegate.getTrackCount());
                assertTrue(Files.exists(path));
                events.sendEvent(ThreadEvent.onLeave(this));
                assertFalse(Files.exists(path));
            }
        }
    }

    @Test
    void protectedFilesSurviveBothStartupAndThreadCleanup() throws Exception {
        var events = new EventService();
        var path = Files.createTempFile(directory, "protected", ".tmp");
        LegacyFileEventTracker.registerProtectedPath(directory.toString());
        try (var files = new LegacyFileEventTracker(events, true)) {
            files.activate();
            events.sendEvent(FileEvent.onFile(this, path.toFile(), this));
            files.start();
            assertTrue(Files.exists(path));
            events.sendEvent(ThreadEvent.onEnter(this, false));
            events.sendEvent(FileEvent.onFile(this, path.toFile(), this));
            events.sendEvent(ThreadEvent.onLeave(this));
            assertTrue(Files.exists(path));
        } finally {
            LegacyFileEventTracker.deleteStrategy.protectedPaths.remove(directory.toString());
        }
    }

    @Test
    void defaultsUseGcAndCloseRemovesListenersFromTheSuppliedOwner() throws Exception {
        var events = new EventService();
        var files = new LegacyFileEventTracker(events, false);
        files.activate();
        files.start();
        var path = Files.createTempFile(directory, "gc", ".tmp");
        events.sendEvent(FileEvent.onFile(this, path.toFile(), this));
        assertEquals(1, files.gc.delegate.getTrackCount());
        files.close();
        files.close();
        events.sendEvent(FileEvent.onFile(this, path.toFile(), this));
        events.sendEvent(ThreadEvent.onEnter(this, false));
        assertEquals(1, files.gc.delegate.getTrackCount());
        assertNull(files.threads.get());
        assertTrue(Files.exists(path));
    }
}
