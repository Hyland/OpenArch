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

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.ecm.core.blob.binary.BlobKeySlot;
import com.hyland.openarch.runtime.kv.KeyValueServiceImpl;
import com.hyland.openarch.runtime.kv.KeyValueStore;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;

/**
 * Tests the blob garbage collection done with sorted files on local disk.
 */
public class TestDiskGCStrategy {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static final BlobGCOptions OPTIONS = new BlobGCOptions(1, true, 4_096, 16);

    @TempDir
    Path tmp;

    private KeyValueServiceImpl keyValues;

    private KeyValueStore store;

    private long previousWriteTtl;

    private java.time.Duration previousActiveCache;

    private class Node extends AbstractBlobGarbageCollector {

        final Set<String> blobs;

        Node(Set<String> blobs) {
            this.blobs = blobs;
            // tiny sort memory, to force several chunks to be merged
            setOptions(new BlobGCOptions(1, true, 4_096, 1024));
        }

        @Override
        public String getStorageAddress() {
            return "test";
        }

        @Override
        protected String getId() {
            return "test";
        }

        @Override
        protected KeyValueStore getKVStore() {
            return store;
        }

        @Override
        public void computeToDelete() {
            blobs.stream().filter(markingState.slot()::contains).forEach(this::addCandidate);
        }

        @Override
        protected long removeUnmarkedBlob(String key, boolean delete) {
            if (!blobs.contains(key)) {
                return -1;
            }
            if (delete) {
                blobs.remove(key);
            }
            return 1;
        }
    }

    @BeforeEach
    public void setUp() {
        keyValues = new KeyValueServiceImpl(List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        store = keyValues.getKeyValueStore(AbstractBlobGarbageCollector.GC_KV_STORE_NAME_PREFIX + UUID.randomUUID());
        previousWriteTtl = AbstractBlobGarbageCollector.GC_WRITE_TTL_SECONDS;
        previousActiveCache = AbstractBlobGarbageCollector.GC_ACTIVE_CACHE;
        AbstractBlobGarbageCollector.GC_WRITE_TTL_SECONDS = 0;
        AbstractBlobGarbageCollector.GC_ACTIVE_CACHE = java.time.Duration.ZERO;
    }

    @AfterEach
    public void tearDown() {
        AbstractBlobGarbageCollector.GC_WRITE_TTL_SECONDS = previousWriteTtl;
        AbstractBlobGarbageCollector.GC_ACTIVE_CACHE = previousActiveCache;
        keyValues.stop();
    }

    private static String key(int i) {
        // scattered, not in sorted order
        return String.format("%08x", (i * 2654435761L) & 0xffffffffL) + "-" + i;
    }

    private static Path runDirectory(AbstractBlobGarbageCollector node) {
        return ((DiskGCStrategy) node.gcStrategy).getDirectory();
    }

    @Test
    public void testSameResultAsInMemory() throws IOException {
        int n = 5000;
        Set<String> all = IntStream.range(0, n).mapToObj(TestDiskGCStrategy::key)
                                   .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> live = IntStream.range(0, n)
                                    .filter(i -> i % 3 != 0)
                                    .mapToObj(TestDiskGCStrategy::key)
                                    .collect(Collectors.toSet());
        // references to blobs that don't exist are harmless, and duplicates are tolerated
        List<String> references = new ArrayList<>(live);
        references.addAll(live);
        references.add("not-a-blob");

        Set<String> expected = new LinkedHashSet<>(all);
        expected.removeAll(live);

        Node node = new Node(new LinkedHashSet<>(all));
        node.start(true, BlobKeySlot.ALL);
        Path dir = runDirectory(node);
        references.forEach(node::markReferenced);
        node.stop(true);

        assertEquals(live, node.blobs);
        assertEquals(expected.size(), node.getStatus().getNumBinariesGC());
        assertFalse(Files.exists(dir), "run directory must be removed");
    }

    @Test
    public void testWriterMarkProtectsBlob() {
        Node node = new Node(new LinkedHashSet<>(Set.of("a1", "b2", "c3")));
        node.start(true, BlobKeySlot.ALL);
        node.markReferenced("a1");
        assertTrue(node.markForWrite("b2"));
        node.stop(true);
        assertEquals(Set.of("a1", "b2"), node.blobs);
    }

    @Test
    public void testCountingOnly() throws IOException {
        Node node = new Node(new LinkedHashSet<>(Set.of("a1", "b2", "c3")));
        node.start(false, BlobKeySlot.ALL);
        Path dir = runDirectory(node);
        node.markReferenced("a1");
        node.stop(false);
        assertEquals(3, node.blobs.size());
        assertEquals(2, node.getStatus().getNumBinariesGC());
        assertFalse(Files.exists(dir));
    }

    @Test
    public void testEmptyCandidates() {
        Node node = new Node(new LinkedHashSet<>());
        node.start(true, BlobKeySlot.ALL);
        assertTrue(node.isCandidatesEmpty());
        node.stop(true);
    }

    @Test
    public void testKeysWithLineSeparatorsAreNeverDeleted() {
        Node node = new Node(new LinkedHashSet<>(Set.of("a\nb", "c\rd", "e5")));
        node.start(true, BlobKeySlot.ALL);
        node.stop(true);
        assertEquals(Set.of("a\nb", "c\rd"), node.blobs);
    }

    @Test
    public void testFailureCleansUpAndDeletesNothing() throws IOException {
        Node node = new Node(new LinkedHashSet<>(Set.of("a1", "b2"))) {
            @Override
            protected long removeUnmarkedBlob(String key, boolean delete) {
                throw new IllegalStateException("boom");
            }
        };
        node.start(true, BlobKeySlot.ALL);
        Path dir = runDirectory(node);
        assertThrows(IllegalStateException.class, () -> node.stop(true));
        assertEquals(Set.of("a1", "b2"), node.blobs);
        assertFalse(Files.exists(dir));
        assertFalse(node.isInProgress());
    }

    @Test
    public void testRunFilesAndManifest() throws IOException {
        Path dir = tmp.resolve("p/7");
        try (DiskGCStrategy run = new DiskGCStrategy(tmp, "p", "7", BlobKeySlot.ALL, OPTIONS)) {
            for (String k : List.of("d", "b", "a", "c", "b")) {
                run.addCandidate(k);
            }
            run.addCandidate("bad\nkey");
            run.finishCandidates();
            run.addReference("b");
            run.addReference("zz");
            run.finishReferences();
            List<String> result;
            try (Stream<String> keys = run.unreferencedCandidates()) {
                result = keys.toList();
            }
            assertEquals(List.of("a", "c", "d"), result);
            String manifest = Files.readString(run.getDirectory().resolve("manifest.json"));
            // startedAt is the only non-deterministic field
            ObjectNode actual = (ObjectNode) MAPPER.readTree(manifest);
            assertTrue(actual.has("startedAt"), manifest);
            actual.remove("startedAt");
            String expected = """
                    {
                      "providerId" : "p",
                      "runCounter" : "7",
                      "slot" : "ALL",
                      "candidates" : 5,
                      "references" : 2,
                      "skippedKeys" : 1,
                      "candidatesSorted" : 4,
                      "referencesSorted" : 2,
                      "state" : "SWEEPING"
                    }
                    """;
            assertEquals(MAPPER.readTree(expected), actual, manifest);
        }
        assertFalse(Files.exists(dir));
    }

    @Test
    public void testUnsortedFileIsDetected() throws IOException {
        try (DiskGCStrategy run = new DiskGCStrategy(tmp, "p", "3", BlobKeySlot.ALL, OPTIONS)) {
            run.addCandidate("a");
            run.addCandidate("b");
            run.finishCandidates();
            run.addReference("a");
            run.finishReferences();
            Files.writeString(run.getDirectory().resolve("candidates.sorted.txt"), "b\na\n");
            assertThrows(IllegalStateException.class, run::unreferencedCandidates);
        }
    }

    @Test
    public void testUnsortedLiveFileIsDetected() throws IOException {
        try (DiskGCStrategy run = new DiskGCStrategy(tmp, "p", "4", BlobKeySlot.ALL, OPTIONS)) {
            run.addCandidate("a");
            run.finishCandidates();
            run.addReference("a");
            run.finishReferences();
            // the merge alone would drop "a" as referenced without ever reading the trailing "a"
            Files.writeString(run.getDirectory().resolve("live.sorted.txt"), "z\na\n");
            assertThrows(IllegalStateException.class, run::unreferencedCandidates);
        }
    }

    @Test
    public void testDotNamesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new DiskGCStrategy(tmp, "..", "1", BlobKeySlot.ALL, OPTIONS));
        assertThrows(IllegalArgumentException.class, () -> new DiskGCStrategy(tmp, "p", ".", BlobKeySlot.ALL, OPTIONS));
    }

    @Test
    public void testStaleRunsAreRemoved() throws IOException {
        Path stale = Files.createDirectories(tmp.resolve("p/1"));
        Files.writeString(stale.resolve("candidates.txt"), "x\n");
        Path other = Files.createDirectories(tmp.resolve("p-x/1"));
        try (DiskGCStrategy run = new DiskGCStrategy(tmp, "p", "2", BlobKeySlot.ALL, OPTIONS)) {
            assertFalse(Files.exists(stale));
            assertTrue(Files.exists(other));
        }
    }
}
