/*
 * (C) Copyright 2019-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class TestLocalBlobConfiguration {

    @TempDir
    Path directory;

    @Test
    public void testPathDefault() throws IOException {
        Map<String, String> properties = Collections.emptyMap();
        LocalBlobStoreConfiguration config = new LocalBlobStoreConfiguration(properties, directory);
        assertEquals(directory.resolve("binaries/data"), config.storageDir);
    }

    @Test
    public void testPathRelative() throws IOException {
        Map<String, String> properties = Collections.singletonMap("path", "foo");
        LocalBlobStoreConfiguration config = new LocalBlobStoreConfiguration(properties, directory);
        assertEquals(directory.resolve("foo/data"), config.storageDir);
    }

    @Test
    public void testPathAbsolute() throws IOException {
        Map<String, String> properties = Collections.singletonMap("path", directory.resolve("foo").toString());
        LocalBlobStoreConfiguration config = new LocalBlobStoreConfiguration(properties, directory.resolve("unused"));
        assertEquals(directory.resolve("foo/data"), config.storageDir);
    }

    @Test
    public void testPathDotDot() throws IOException {
        // put binaries at a path that has to be canonicalized
        Map<String, String> properties = Collections.singletonMap("path", "binaries/../newbinaries");
        LocalBlobStoreConfiguration config = new LocalBlobStoreConfiguration(properties, directory);
        assertEquals(directory.resolve("newbinaries/data"), config.storageDir);
    }

    @Test
    public void testNamespace() throws IOException {
        Map<String, String> properties = Collections.singletonMap("namespace", "myns");
        LocalBlobStoreConfiguration config = new LocalBlobStoreConfiguration(properties, directory);
        assertEquals(directory.resolve("binaries_myns/data"), config.storageDir);
    }

}
