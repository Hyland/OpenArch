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

import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.jtajca.ImperativeTransactionFacility;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

public abstract class NativeBlobStoreTest extends TestAbstractBlobStore {

    @TempDir
    protected Path directory;

    protected AnnotationConfigApplicationContext context;

    private ImperativeTransactionFacility transactions;

    private MockedStatic<Framework> legacy;

    protected BlobProvider newProvider(BlobStoreServices services) {
        return new InMemoryBlobProvider(services);
    }

    protected Map<String, String> providerProperties(String name) {
        return Map.of();
    }

    protected String[] providerNames() {
        return new String[] { "test", "other" };
    }

    protected void configureContext(AnnotationConfigApplicationContext context) {
    }

    protected void beforeContextRefresh() throws Exception {
    }

    protected void afterContextClose() throws Exception {
    }

    protected void asyncDigestRequested(String provider, String key) {
        throw new AssertionError("Unexpected asynchronous digest");
    }

    @BeforeEach
    @Override
    public void setUp() throws IOException {
        legacy = mockStatic(Framework.class);
        transactions = ImperativeTransactionFacility.open(300);
        context = new AnnotationConfigApplicationContext();
        context.register(KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class);
        configureContext(context);
        context.registerBean(BlobStoreServices.class, () -> new BlobStoreServices(
                () -> context.getBean(BlobService.class), this::asyncDigestRequested,
                context.getBean(KeyValueService.class), directory));
        try {
            beforeContextRefresh();
        } catch (Exception e) {
            throw new IOException("Cannot prepare native blob store test", e);
        }
        for (String name : providerNames()) {
            context.registerBean(name + "Definition", BlobProviderConfiguration.class,
                    () -> new BlobProviderConfiguration(name, () -> newProvider(context.getBean(BlobStoreServices.class)),
                            providerProperties(name)));
        }
        context.refresh();
        services = context.getBean(BlobStoreServices.class);
        blobService = context.getBean(BlobService.class);
        super.setUp();
    }

    @AfterEach
    @Override
    public void tearDown() throws IOException {
        try {
            if (transactions != null && TransactionHelper.isTransactionActive()) {
                TransactionHelper.setTransactionRollbackOnly();
                TransactionHelper.commitOrRollbackTransaction();
            }
            if (bs != null) {
                super.tearDown();
            }
        } finally {
            try {
                if (context != null) {
                    context.close();
                }
            } finally {
                try {
                    afterContextClose();
                } catch (Exception e) {
                    throw new IOException("Cannot clean up native blob store test", e);
                } finally {
                    try {
                        if (transactions != null) {
                            transactions.close();
                        }
                    } finally {
                        try {
                            if (legacy != null) {
                                legacy.verifyNoInteractions();
                            }
                        } finally {
                            if (legacy != null) {
                                legacy.close();
                            }
                        }
                    }
                }
            }
        }
    }
}
