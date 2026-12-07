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
import static org.apache.commons.io.output.NullOutputStream.NULL_OUTPUT_STREAM;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;

import java.io.IOException;
import java.io.OutputStream;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.KeyStrategy.WriteObserver;

public class TestKeyStrategies {

    protected static final String ABC = "abc";

    protected static final String ABC_MD5 = "900150983cd24fb0d6963f7d28e17f72";

    @Test
    public void testKeyStrategyDigest() throws IOException {
        KeyStrategy ks = new KeyStrategyDigest("MD5");

        assertTrue(ks.useDeDuplication());
        assertNull(ks.getDigestFromKey("deadbeef"));

        // write observer / key computer
        BlobContext blobContext = new BlobContext(null, "foo", "bar");
        BlobWriteContext c = ks.getBlobWriteContext(blobContext);
        WriteObserver writeObserver = c.writeObserver;
        @SuppressWarnings("resource")
        OutputStream out = writeObserver.wrap(NULL_OUTPUT_STREAM);
        out.write(ABC.getBytes(UTF_8), 0, 3);
        out.flush();
        writeObserver.done();
        assertEquals(ABC_MD5, c.getKey());

        // equals
        KeyStrategy ks2 = new KeyStrategyDigest("MD5");
        KeyStrategy ks3 = new KeyStrategyDigest("SHA-256");
        assertEquals(ks, ks2);
        assertNotEquals(ks, ks3);
    }

    @Test
    public void testKeyStrategyDigestIsValidDigest() {
        KeyStrategyDigest ks = new KeyStrategyDigest("MD5");
        assertEquals("MD5", ks.digestAlgorithm);
        assertEquals("[0-9a-f]{32}", ks.digestPattern.toString());
        assertFalse(ks.isValidDigest("dead"));
        assertFalse(ks.isValidDigest("d41d8cd98f00b204e9800998ecf8427e-0"));
        assertTrue(ks.isValidDigest("d41d8cd98f00b204e9800998ecf8427e"));
        ks = new KeyStrategyDigest("SHA-256");
        assertEquals("SHA-256", ks.digestAlgorithm);
        assertEquals("[0-9a-f]{64}", ks.digestPattern.toString());
        assertFalse(ks.isValidDigest("dead"));
        assertTrue(ks.isValidDigest("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"));
        ks = new KeyStrategyDigest("SHA-512");
        assertEquals("SHA-512", ks.digestAlgorithm);
        assertEquals("[0-9a-f]{128}", ks.digestPattern.toString());
        assertFalse(ks.isValidDigest("dead"));
        assertTrue(ks.isValidDigest(
                "cf83e1357eefb8bdf1542850d66d8007d620e4050b5715dc83f4a921d36ce9ce47d0d13c5d85f2b0ff8318d2877eec2f63b931bd47417a81a538327af927da3e"));
    }

    @Test
    public void testKeyStrategyDocId() {
        KeyStrategy ks = KeyStrategyDocId.instance();

        assertFalse(ks.useDeDuplication());
        assertNull(ks.getDigestFromKey("deadbeef"));

        // write observer / key computer
        BlobContext blobContext = new BlobContext(null, "docid1", SYSFILE_BLOB);
        BlobWriteContext c = ks.getBlobWriteContext(blobContext);
        assertNull(c.writeObserver);
        assertEquals("docid1", c.getKey());

        // equals
        KeyStrategy ks2 = new KeyStrategyDocId();
        assertEquals(ks, ks2);
    }

    @Test
    public void testKeyStrategyManagedKeepsTheKeyOfAManagedBlob() {
        KeyStrategy ks = new KeyStrategyManaged();

        assertEquals("abc", ks.getBlobWriteContext(new BlobContext(managedBlob("source", "source:abc"))).getKey());
    }

    @Test
    public void testKeyStrategyRandom() {
        KeyStrategy ks = new KeyStrategyRandom();

        assertFalse(ks.useDeDuplication());
        assertNull(ks.getDigestFromKey("deadbeef"));
        assertNull(ks.getBlobWriteContext(new BlobContext(new StringBlob(ABC))).writeObserver);

        // a managed blob doesn't keep its key: each write gets a new one
        ManagedBlob blob = managedBlob("source", "source:abc");
        String key1 = ks.getBlobWriteContext(new BlobContext(blob)).getKey();
        String key2 = ks.getBlobWriteContext(new BlobContext(blob)).getKey();
        assertNotEquals("abc", key1);
        assertNotEquals(key1, key2);
        // a random positive number, suffixed so that it can't be taken for a digest
        assertTrue(key1.matches("\\d+-0"), key1);
        assertFalse(new KeyStrategyDigest("MD5").isValidDigest(key1));
        // a key is computed once per write
        BlobWriteContext c = ks.getBlobWriteContext(new BlobContext(new StringBlob(ABC)));
        assertEquals(c.getKey(), c.getKey());

        // equals
        assertEquals(ks, new KeyStrategyRandom());
        assertEquals(ks.hashCode(), new KeyStrategyRandom().hashCode());
        assertNotEquals(ks, new KeyStrategyManaged());
    }

    protected static ManagedBlob managedBlob(String providerId, String key) {
        ManagedBlob blob = mock(ManagedBlob.class);
        when(blob.getProviderId()).thenReturn(providerId);
        when(blob.getKey()).thenReturn(key);
        return blob;
    }
}
