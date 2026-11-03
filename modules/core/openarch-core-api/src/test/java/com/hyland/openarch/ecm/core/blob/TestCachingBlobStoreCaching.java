/*
 * (C) Copyright 2021-2026 Hyland (https://www.hyland.com/).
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAmount;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.ByteArrayBlob;
import com.hyland.openarch.runtime.kv.DefaultKeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;

/**
 * Tests the pure caching aspects of the CachingBlobStore.
 *
 * @since 11.5
 */
public class TestCachingBlobStoreCaching {

    protected static final Blob BLOB_30 = new ByteArrayBlob(new byte[30]);

    protected static final Blob BLOB_150 = new ByteArrayBlob(new byte[150]);

    @TempDir
    protected Path dir;

    protected MutableClock clock;

    private DefaultKeyValueService keyValues;

    private BlobStoreServices services;

    @BeforeEach
    public void setUp() throws IOException {
        keyValues = new DefaultKeyValueService(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        services = new BlobStoreServices(() -> {
            throw new AssertionError("Unexpected managed blob");
        }, (provider, key) -> {
            throw new AssertionError("Unexpected asynchronous digest");
        }, keyValues, dir);
    }

    @AfterEach
    public void tearDown() {
        keyValues.close();
    }

    protected CachingBlobStore getStore(long maxSize, long maxCount, long minAge) {
        BlobStore emptyStore = new EmptyBlobStore("empty", "empty", KeyStrategyDocId.instance(), services);
        CachingConfiguration config = new CachingConfiguration(dir, maxSize, maxCount, minAge);
        CachingBlobStore store = new CachingBlobStore("test", "test", emptyStore, config, services);
        store.clearOldBlobsInterval = 0; // clear immediately
        clock = new MutableClock();
        store.clock = clock;
        return store;
    }

    protected void advanceClock(long seconds) {
        clock.add(Duration.ofSeconds(seconds));
    }

    protected long getDirCount() {
        return dir.toFile().listFiles().length;
    }

    protected long getDirSize() {
        long size = 0;
        for (File f : dir.toFile().listFiles()) {
            size += f.length();
        }
        return size;
    }

    protected boolean exists(String path) {
        return Files.exists(dir.resolve(path));
    }

    @Test
    public void testCachingBlobStoreMaxSize() throws IOException {
        CachingBlobStore store = getStore(100, 9999, 1); // 100 bytes max
        assertEquals(0, getDirCount());
        assertEquals(0, getDirSize());
        String key;

        key = store.writeBlob(new BlobContext(BLOB_30, "1", SYSFILE_BLOB));
        assertEquals("1", key);
        assertTrue(exists("1"));
        assertEquals(1, getDirCount());
        assertEquals(30, getDirSize());

        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_30, "2", SYSFILE_BLOB));
        assertEquals("2", key);
        assertTrue(exists("1"));
        assertTrue(exists("2"));
        assertEquals(2, getDirCount());
        assertEquals(60, getDirSize());

        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_30, "3", SYSFILE_BLOB));
        assertEquals("3", key);
        assertTrue(exists("1"));
        assertTrue(exists("2"));
        assertTrue(exists("3"));
        assertEquals(3, getDirCount());
        assertEquals(90, getDirSize());

        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_30, "4", SYSFILE_BLOB));
        assertEquals("4", key);
        assertFalse(exists("1"));
        assertTrue(exists("2"));
        assertTrue(exists("3"));
        assertTrue(exists("4"));
        assertEquals(3, getDirCount());
        assertEquals(90, getDirSize());

        // store something bigger than the whole cache
        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_150, "5", SYSFILE_BLOB));
        assertEquals("5", key);
        assertFalse(exists("2"));
        assertFalse(exists("3"));
        assertFalse(exists("4"));
        assertTrue(exists("5"));
        assertEquals(1, getDirCount());
        assertEquals(150, getDirSize());

        // clear
        store.clear();
        assertEquals(0, getDirCount());
        assertEquals(0, getDirSize());
    }

    @Test
    public void testCachingBlobStoreMaxCount() throws IOException {
        CachingBlobStore store = getStore(1000, 3, 1); // 3 files max
        assertEquals(0, getDirCount());
        assertEquals(0, getDirSize());
        String key;

        key = store.writeBlob(new BlobContext(BLOB_30, "1", SYSFILE_BLOB));
        assertEquals("1", key);
        assertTrue(exists("1"));
        assertEquals(1, getDirCount());

        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_30, "2", SYSFILE_BLOB));
        assertEquals("2", key);
        assertTrue(exists("1"));
        assertTrue(exists("2"));
        assertEquals(2, getDirCount());

        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_30, "3", SYSFILE_BLOB));
        assertEquals("3", key);
        assertTrue(exists("1"));
        assertTrue(exists("2"));
        assertTrue(exists("3"));
        assertEquals(3, getDirCount());

        advanceClock(2);
        key = store.writeBlob(new BlobContext(BLOB_30, "4", SYSFILE_BLOB));
        assertEquals("4", key);
        assertFalse(exists("1"));
        assertTrue(exists("2"));
        assertTrue(exists("3"));
        assertTrue(exists("4"));
        assertEquals(3, getDirCount());
    }

    @Test
    public void testCachingBlobStoreMinAge() throws IOException {
        CachingBlobStore store = getStore(1000, 1, 10); // 10s min age, 1 file max
        assertEquals(0, getDirCount());
        assertEquals(0, getDirSize());
        String key;

        key = store.writeBlob(new BlobContext(BLOB_30, "1", SYSFILE_BLOB));
        assertEquals("1", key);
        assertTrue(exists("1"));
        assertEquals(1, getDirCount());

        advanceClock(5);
        key = store.writeBlob(new BlobContext(BLOB_30, "2", SYSFILE_BLOB));
        assertEquals("2", key);
        assertTrue(exists("1"));
        assertTrue(exists("2"));
        assertEquals(2, getDirCount());

        advanceClock(7); // advance beyond min age for first file
        key = store.writeBlob(new BlobContext(BLOB_30, "3", SYSFILE_BLOB));
        assertEquals("3", key);
        assertFalse(exists("1"));
        assertTrue(exists("2"));
        assertTrue(exists("3"));
        assertEquals(2, getDirCount());
    }

    @Test
    public void testCachingBlobStoreKey() throws IOException {
        CachingBlobStore store = getStore(100, 9999, 1);
        String id;
        String key;

        // complex key allowed
        id = "10623fe9-1646-40f0-83d6-bda1ba43d305@Llxny6HoJ1_C8CJGJ1rLpRnpWJri4qAS";
        key = store.writeBlob(new BlobContext(BLOB_30, id, SYSFILE_BLOB));
        assertEquals(id, key);

        // key with slash allowed
        id = "foo/bar/baz";
        key = store.writeBlob(new BlobContext(BLOB_30, id, SYSFILE_BLOB));
        assertEquals(id, key);
    }

    protected static class MutableClock extends Clock {

        protected Instant instant;

        protected final ZoneId zone;

        public MutableClock() {
            this(Instant.now(), ZoneId.systemDefault());
        }

        public MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }

        public void set(Instant instant) {
            this.instant = instant;
        }

        public void add(TemporalAmount amountToAdd) {
            instant = instant.plus(amountToAdd);
        }
    }

}
