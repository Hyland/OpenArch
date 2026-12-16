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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

public class TestInMemoryBlobStore extends BlobStoreTest {

    @Override
    protected Map<String, String> providerProperties(String name) {
        return "test".equals(name) ? Map.of("allowByteRange", "true") : Map.of();
    }

    @Test
    public void testPrefixOperations() throws IOException {
        BlobStore raw = bs.unwrap();
        String key1 = bs.writeBlob(blobContext(ID1, FOO));
        String key2 = bs.writeBlob(blobContext(ID2, BAR));

        assertTrue(raw.exists(key1));
        assertFalse(raw.exists(key1 + "-missing"));
        try (Stream<String> keys = raw.listKeys("")) {
            assertEquals(Stream.of(key1, key2).sorted().toList(), keys.toList());
        }
        try (Stream<String> keys = raw.listKeys(key2)) {
            assertEquals(List.of(key2), keys.toList());
        }

        raw.deleteByPrefix(key1);

        assertFalse(raw.exists(key1));
        assertTrue(raw.exists(key2));
    }

    @Test
    public void testExistsIgnoresByteRange() throws IOException {
        BlobStore raw = bs.unwrap();
        String key = bs.writeBlob(blobContext(ID1, FOO));

        assertTrue(raw.exists(key + ";0;2"));
        assertFalse(raw.exists(key + "-missing;0;2"));
    }

    @Test
    public void testOpenStream() throws IOException {
        BlobStore raw = bs.unwrap();
        String key = bs.writeBlob(blobContext(ID1, FOO));

        Optional<InputStream> stream = raw.openStream(key);
        assertTrue(stream.isPresent());
        try (InputStream in = stream.get()) {
            assertEquals(FOO, new String(in.readAllBytes(), UTF_8));
        }
        assertTrue(raw.openStream(key + "-missing").isEmpty());
    }
}
