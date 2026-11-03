/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

public class TestBlobManager {

    private static final String DUMMY = "dummy";

    @TempDir
    Path directory;

    private AnnotationConfigApplicationContext context;

    protected BlobService blobService;

    @BeforeEach
    void startProviders() {
        context = new AnnotationConfigApplicationContext();
        context.register(KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class);
        context.registerBean(BlobStoreServices.class, () -> new BlobStoreServices(
                () -> context.getBean(BlobService.class), (provider, key) -> {
                    throw new AssertionError("Unexpected asynchronous digest");
                }, context.getBean(KeyValueService.class), directory));
        for (String name : new String[] { "default", "otherdefault", DUMMY, "fromdoc", "fromdoc2" }) {
            Map<String, String> properties = switch (name) {
                case "default" -> Map.of("kind", "main");
                case "otherdefault" -> Map.of("kind", "other");
                default -> Map.of();
            };
            context.registerBean(name + "Definition", BlobProviderConfiguration.class,
                    () -> new BlobProviderConfiguration(name, DummyBlobProvider::new, properties));
        }
        context.registerBean("memoryDefinition", BlobProviderConfiguration.class,
                () -> new BlobProviderConfiguration("memwithbyterange",
                        () -> new InMemoryBlobProvider(context.getBean(BlobStoreServices.class)),
                        Map.of("allowByteRange", "true")));
        context.refresh();
        blobService = context.getBean(BlobService.class);
    }

    @AfterEach
    void stopProviders() {
        context.close();
    }

    @Test
    public void testDummyRegistration() throws Exception {
        BlobProvider dummyBlobProvider = blobService.getBlobProvider(DUMMY);
        assertNotNull(dummyBlobProvider);
    }

    @Test
    public void testGetBlobProviders() throws Exception {
        Map<String, BlobProvider> providers = blobService.getBlobProviders();
        assertEquals(6, providers.size());
    }

    @Test
    public void testDefaultAndNamespace() throws Exception {
        BlobProvider def = blobService.getBlobProvider("default");
        BlobProvider other1 = blobService.getBlobProviderWithNamespace("providerNotRegisteredInXML", "default");
        BlobProvider other2 = blobService.getBlobProviderWithNamespace("otherProviderNotRegisteredInXML", "otherdefault");
        assertNotNull(def);
        assertEquals(def.getClass(), other1.getClass());
        assertEquals(def.getClass(), other2.getClass());
        // check that the blob providers come from two different defaults
        assertEquals("main", other1.getProperties().get("kind"));
        assertEquals("other", other2.getProperties().get("kind"));
        // put a blob in the default one
        String key = def.writeBlob(new StringBlob("foo"));
        assertEquals("foo", readBlob(def, key));
        assertNull(readBlob(other1, key));
        assertNull(readBlob(other2, key));
        // put a blob in the first namespaced one
        String key2 = other1.writeBlob(new StringBlob("bar"));
        // make sure there's no key collision
        assertEquals("foo", readBlob(def, key));
        assertEquals("bar", readBlob(other1, key2));
        assertNull(readBlob(other2, key));
        assertNull(readBlob(other2, key2));
    }

    protected static String readBlob(BlobProvider blobProvider, String key) {
        try {
            BlobInfo blobInfo = new BlobInfo();
            blobInfo.setKey(key);
            Blob blob = blobProvider.readBlob(blobInfo);
            return blob.getString();
        } catch (IOException e) {
            assertEquals(e.getMessage(), "Unknown blob: " + key);
            return null;
        }
    }

}
