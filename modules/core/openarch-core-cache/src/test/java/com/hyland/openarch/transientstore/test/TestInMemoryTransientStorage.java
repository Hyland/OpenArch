/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.transientstore.test;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.transientstore.AbstractTransientStore;
import com.hyland.openarch.ecm.core.transientstore.SimpleTransientStore;
import com.hyland.openarch.ecm.core.transientstore.TransientStoreServiceImpl;
import com.hyland.openarch.ecm.core.transientstore.api.MaximumTransientSpaceExceeded;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStore;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfig;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreConfiguration;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreProvider;
import com.hyland.openarch.ecm.core.transientstore.api.TransientStoreService;
import com.hyland.openarch.ecm.core.transientstore.config.TransientStoreAutoConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

public class TestInMemoryTransientStorage {

    @TempDir
    Path directory;

    private AnnotationConfigApplicationContext context;

    private TransientStoreService tss;

    @BeforeEach
    void startStores() {
        context = new AnnotationConfigApplicationContext();
        context.register(KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class,
                TransientStoreAutoConfiguration.class);
        context.registerBean("defaultStore", TransientStoreConfiguration.class,
                () -> new TransientStoreConfiguration(new TransientStoreConfig("default"),
                        () -> new SimpleTransientStore(directory)));
        context.registerBean("testStore", TransientStoreConfiguration.class,
                () -> new TransientStoreConfiguration(new TransientStoreConfig("testStore")));
        context.registerBean("microStore", TransientStoreConfiguration.class,
                () -> new TransientStoreConfiguration(
                        new TransientStoreConfig("microStore", null, 0, 0, null, null, Map.of())));
        context.registerBean("miniStore", TransientStoreConfiguration.class,
                () -> new TransientStoreConfiguration(
                        new TransientStoreConfig("miniStore", null, 0, 1, null, null, Map.of())));
        context.registerBean("testPath", TransientStoreConfiguration.class,
                () -> new TransientStoreConfiguration(new TransientStoreConfig("testPath",
                        directory.resolve("test").toString(), null, null, null, null, Map.of())));
        context.refresh();
        tss = context.getBean(TransientStoreService.class);
    }

    @AfterEach
    void stopStores() {
        try {
            if (tss != null) {
                ((TransientStoreServiceImpl) tss).cleanUpStores();
            }
        } finally {
            context.close();
        }
    }

    @Test
    public void verifyServiceDeclared() throws Exception {

        assertNotNull(tss);

        TransientStore ts = tss.getStore("testStore");
        assertNotNull(ts);

        TransientStore ts2 = tss.getStore("microStore");
        assertNotNull(ts2);

        TransientStore ts3 = tss.getStore("miniStore");
        assertNotNull(ts3);

    }

    protected void putEntry(TransientStore ts, String id) {
        ts.putParameter(id, "A", String.valueOf(1));
        ts.putParameter(id, "B", "b");
        String content = "FakeContent";
        Blob blob = new StringBlob(content);
        blob.setFilename("fake.txt");
        blob.setMimeType("text/plain");
        blob.setDigest(DigestUtils.md5Hex(content));
        ts.putBlob(id, blob);
    }

    @Test
    public void verifyDefaultAndFallback() {
        TransientStore def = tss.getStore("default");
        TransientStore other1 = tss.getStore("storeNotRegisteredInXML");
        TransientStore other2 = tss.getStore("otherStoreNotRegisteredInXML");
        assertEquals(def.getClass(), other1.getClass());
        assertEquals(def.getClass(), other2.getClass());
        // put a key in the default one
        def.putParameter("foo", "A", "bar");
        assertEquals("bar", def.getParameter("foo", "A"));
        // make sure there's no key collision
        assertNull(other1.getParameter("foo", "A"));
        // put a key in the first derived one
        other1.putParameter("gee", "B", "moo");
        // make sure there's no key collision
        assertNull(def.getParameter("gee", "B"));
        assertNull(other2.getParameter("gee", "B"));
    }

    @Test
    public void verifyStorage() throws Exception {

        TransientStore ts = tss.getStore("testStore");
        TransientStoreProvider tsm = (TransientStoreProvider) ts;

        long size = ((AbstractTransientStore) ts).getStorageSize();
        assertEquals(0, size);

        putEntry(ts, "1");

        // check FS
        File cacheDir = ((AbstractTransientStore) ts).getCachingDirectory("1");
        assertTrue(cacheDir.exists());
        File[] cacheEntries = cacheDir.listFiles();
        assertTrue(cacheEntries.length > 0);

        // check that entry is stored
        assertTrue(ts.exists("1"));
        assertFalse(ts.isCompleted("1"));
        assertEquals(1, tsm.keySet().size());
        assertTrue(tsm.keySet().contains("1"));
        assertEquals(11, ts.getSize("1"));
        assertEquals("1", ts.getParameter("1", "A"));
        assertEquals("b", ts.getParameter("1", "B"));
        Blob blob = ts.getBlob("1");
        assertNotNull(blob);
        assertEquals("fake.txt", blob.getFilename());
        assertEquals("text/plain", blob.getMimeType());
        assertEquals(DigestUtils.md5Hex("FakeContent"), blob.getDigest());
        assertEquals("FakeContent", IOUtils.toString(blob.getStream(), UTF_8));

        size = ((AbstractTransientStore) ts).getStorageSize();
        assertEquals(11, size);

        // update the entry with a replacement blob
        Blob otherBlob = new StringBlob("FakeContent2");
        otherBlob.setFilename("fake2.txt");
        otherBlob.setMimeType("text/plain");
        ts.putBlob("1", otherBlob);

        // check update
        assertTrue(ts.exists("1"));
        assertEquals(1, tsm.keySet().size());
        assertTrue(tsm.keySet().contains("1"));
        Blob updatedBlob = ts.getBlob("1");
        assertNotNull(updatedBlob);
        assertEquals("fake2.txt", updatedBlob.getFilename());
        size = ((AbstractTransientStore) ts).getStorageSize();
        assertEquals(12, size); // replacement: old blob (11 bytes) replaced by new (12 bytes)

        // move to deletable entries
        // check that still here
        ts.release("1");
        assertTrue(ts.exists("1"));
        assertEquals(1, tsm.keySet().size());
        assertTrue(tsm.keySet().contains("1"));

        // check Remove
        ts.remove("1");
        assertFalse(ts.exists("1"));
        assertEquals(0, tsm.keySet().size());

        size = ((AbstractTransientStore) ts).getStorageSize();
        assertEquals(0, size);
    }

    @Test
    public void verifyNullCases() throws Exception {

        TransientStore ts = tss.getStore("testStore");

        // Non existing entry
        assertFalse(ts.exists("fakeEntry"));
        assertNull(ts.getParameters("fakeEntry"));
        assertNull(ts.getParameter("fakeEntry", "fakeParameter"));
        assertNull(ts.getBlob("fakeEntry"));
        assertEquals(0, ts.getSize("fakeEntry"));
        assertFalse(ts.isCompleted("fakeEntry"));

        // Entry with parameters only
        ts.putParameter("testEntry", "param1", "value");
        assertTrue(ts.exists("testEntry"));
        Map<String, Object> params = ts.getParameters("testEntry");
        assertNotNull(params);
        assertEquals(1, params.size());
        assertNotNull(ts.getParameter("testEntry", "param1"));
        assertNull(ts.getParameter("testEntry", "param2"));
        assertNull(ts.getBlob("testEntry"));

        // Entry with blobs only
        ts.putBlob("otherEntry", new StringBlob("joe"));
        assertTrue(ts.exists("otherEntry"));
        params = ts.getParameters("otherEntry");
        assertNotNull(params);
        assertTrue(params.isEmpty());
        assertNotNull(ts.getBlob("otherEntry"));
    }

    @Test
    public void verifyMaxSizeException() throws Exception {
        TransientStore ts = tss.getStore("microStore");
        assertThrows(MaximumTransientSpaceExceeded.class, () -> putEntry(ts, "A"));
    }

    @Test
    public void verifyDeleteAfterUse() throws Exception {

        TransientStore ts = tss.getStore("miniStore");
        putEntry(ts, "1");

        // check that entry is stored
        assertTrue(ts.exists("1"));
        assertEquals("1", ts.getParameter("1", "A"));
        assertEquals("b", ts.getParameter("1", "B"));
        Blob blob = ts.getBlob("1");
        assertNotNull(blob);
        assertEquals("fake.txt", blob.getFilename());
        assertEquals("text/plain", blob.getMimeType());
        assertEquals("FakeContent", IOUtils.toString(blob.getStream(), UTF_8));

        // move to deletable entries
        // check that deleted
        ts.release("1");

        assertFalse(ts.exists("1"));
    }

    @Test
    public void verifyDeleteOnGC() throws Exception {

        TransientStore ts = tss.getStore("testStore");
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        putEntry(ts, "X");

        // check that entry is stored
        assertTrue(ts.exists("X"));

        // check FS
        File cacheDir = ((AbstractTransientStore) ts).getCachingDirectory("X");
        assertTrue(cacheDir.exists());
        File[] cacheEntries = cacheDir.listFiles();
        assertTrue(cacheEntries.length > 0);

        // do GC for no reason
        tsm.doGC();

        // entry is still here
        assertTrue(ts.exists("X"));

        // file is still here
        cacheEntries = cacheDir.listFiles();
        assertTrue(cacheEntries.length > 0);

        // no remove the entry
        ts.remove("X");

        // do GC
        tsm.doGC();

        // entry is gone
        assertFalse(ts.exists("X"));

        // cache dir is gone
        assertFalse(cacheDir.exists());
    }

    @Test
    public void verifyDeleteAfterUseGC() throws Exception {

        TransientStore ts = tss.getStore("testStore");
        TransientStoreProvider tsm = (TransientStoreProvider) ts;
        putEntry(ts, "foobar");

        // check that entry is stored
        assertTrue(ts.exists("foobar"));
        if (ts instanceof SimpleTransientStore) {
            assertNotNull(((SimpleTransientStore) ts).getL1Cache().getIfPresent("foobar"));
        }

        // move to deletable entries
        // check that still here
        ts.release("foobar");

        assertTrue(ts.exists("foobar"));
        if (ts instanceof SimpleTransientStore) {
            assertNull(((SimpleTransientStore) ts).getL1Cache().getIfPresent("foobar"));
            assertNotNull(((SimpleTransientStore) ts).getL2Cache().getIfPresent("foobar"));
        }

        // do GC
        tsm.doGC();

        // check still here
        assertTrue(ts.exists("foobar"));

        // empty the L2 cache for the in-memory implementation or remove entry for the Redis one
        if (ts instanceof SimpleTransientStore) {
            ((SimpleTransientStore) ts).getL2Cache().invalidate("foobar");
        } else {
            ts.remove("foobar");
        }

        // do GC
        tsm.doGC();

        // check no longer there
        assertFalse(ts.exists("foobar"));
    }

    @Test
    public void verifyStorePathDefault() throws Exception {
        AbstractTransientStore ts = (AbstractTransientStore) tss.getStore("microStore");
        assertEquals(directory.toRealPath().resolve("transientstores/microStore"), ts.getCacheDir().toPath());
    }

    @Test
    public void verifyStorePathCanBeSpecified() throws Exception {
        SimpleTransientStore ts = (SimpleTransientStore) tss.getStore("testPath");
        assertEquals(directory.resolve("test"), ts.getCacheDir().toPath());

    }

    /**
     * {@link TransientStore#getAndPutParameters} merges like {@link TransientStore#putParameters} and returns the
     * parameters as they were before the merge.
     */
    @Test
    public void verifyGetAndPutParametersReturnsPreviousParameters() {
        TransientStore ts = tss.getStore("testStore");
        String key = "getAndPut";

        Map<String, Object> previous = ts.getAndPutParameters(key, Map.of("a", "1"));
        assertTrue(previous.isEmpty(), "absent entry is seen as empty");
        assertTrue(ts.exists(key));

        previous = ts.getAndPutParameters(key, Map.of("b", 2L));
        assertEquals(Map.of("a", "1"), previous);
        assertEquals(Map.of("a", "1", "b", 2L), ts.getParameters(key), "merged, not replaced");
    }

    /**
     * {@link TransientStore#getAndPutParameters} reads the previous parameters atomically with the merge: when N
     * writers each add their own parameter concurrently, exactly one of them sees the N - 1 others.
     */
    @Test
    public void verifyGetAndPutParametersIsAtomicUnderConcurrency() throws Exception {
        TransientStore ts = tss.getStore("testStore");
        String key = "getAndPutConcurrent";
        int writers = 50;
        AtomicInteger sawAllOthers = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                String param = String.valueOf(i);
                futures.add(pool.submit(() -> {
                    if (ts.getAndPutParameters(key, Map.of(param, param)).size() == writers - 1) {
                        sawAllOthers.incrementAndGet();
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(writers, ts.getParameters(key).size(), "no parameter may be lost");
        assertEquals(1, sawAllOthers.get(), "exactly one writer sees all the others");
    }

    /**
     * The conditional {@link TransientStore#getAndPutParameters} merges only while the condition holds, and writes
     * nothing otherwise.
     */
    @Test
    public void verifyConditionalGetAndPutParametersSkipsWhenConditionFails() {
        TransientStore ts = tss.getStore("testStore");
        String key = "getAndPutIf";
        ts.putParameters(key, Map.of("a", "1"));

        Map<String, Object> previous = ts.getAndPutParameters(key, Map.of("b", 2L), current -> false);
        assertEquals(Map.of("a", "1"), previous);
        assertEquals(Map.of("a", "1"), ts.getParameters(key), "nothing merged");

        previous = ts.getAndPutParameters(key, Map.of("b", 2L), current -> current.containsKey("a"));
        assertEquals(Map.of("a", "1"), previous);
        assertEquals(Map.of("a", "1", "b", 2L), ts.getParameters(key));
    }

    /** The parameters of the computing {@link TransientStore#getAndPutParameters} are derived from the current ones. */
    @Test
    public void verifyComputedGetAndPutParametersDerivesFromCurrentState() {
        TransientStore ts = tss.getStore("testStore");
        String key = "getAndPutComputed";
        ts.putParameters(key, Map.of("a", "1"));

        Map<String, Object> previous = ts.getAndPutParameters(key, current -> Map.of());
        assertEquals(Map.of("a", "1"), previous);
        assertEquals(Map.of("a", "1"), ts.getParameters(key), "nothing merged");

        previous = ts.getAndPutParameters(key, current -> Map.of("b", current.get("a") + "2"));
        assertEquals(Map.of("a", "1"), previous);
        assertEquals(Map.of("a", "1", "b", "12"), ts.getParameters(key));
    }

    /**
     * The condition of {@link TransientStore#getAndPutParameters} is evaluated atomically with the merge: when N
     * writers each add their own parameter only while fewer than {@code limit} are present, exactly {@code limit} are
     * added.
     */
    @Test
    public void verifyConditionalGetAndPutParametersIsAtomicUnderConcurrency() throws Exception {
        TransientStore ts = tss.getStore("testStore");
        String key = "getAndPutIfConcurrent";
        int writers = 50;
        int limit = 10;
        AtomicInteger merged = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                String param = String.valueOf(i);
                futures.add(pool.submit(() -> {
                    if (ts.getAndPutParameters(key, Map.of(param, param), current -> current.size() < limit)
                          .size() < limit) {
                        merged.incrementAndGet();
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(limit, ts.getParameters(key).size(), "the condition must see every concurrent merge");
        assertEquals(limit, merged.get(), "the returned state tells whether the merge happened");
    }

}
