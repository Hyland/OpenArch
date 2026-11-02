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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.apache.commons.io.FileUtils;

import com.hyland.openarch.ecm.core.api.RepositoryException;
/**
 * Blob storage in memory, mostly for unit tests.
 *
 * @since 11.1
 */
public class InMemoryBlobProvider extends BlobStoreBlobProvider {

    protected DigestConfiguration digestConfiguration;

    private Path ownedCacheDirectory;

    public InMemoryBlobProvider() {
    }

    public InMemoryBlobProvider(BlobStoreServices services) {
        super(services);
    }

    @Override
    protected BlobStore getBlobStore(String blobProviderId, Map<String, String> properties) throws IOException {
        digestConfiguration = new DigestConfiguration(null, properties);
        PropertyBasedConfiguration config = new PropertyBasedConfiguration(null, properties);
        KeyStrategy keyStrategy = getKeyStrategy();
        BlobStore store = new InMemoryBlobStore(blobProviderId, "mem", config, keyStrategy, services);
        if (isTransactional()) {
            BlobStore transientStore;
            if (store.hasVersioning()) {
                // if versioning is used, we don't need a separate transient store for transactions
                transientStore = store;
            } else {
                transientStore = new InMemoryBlobStore(blobProviderId + ":tmp", "mem_tmp", null, keyStrategy, services);
            }
            store = new TransactionalBlobStore(blobProviderId, store, transientStore, services);
        }
        if (config.getBooleanProperty("test-caching")) { // for tests
            CachingConfiguration cachingConfiguration;
            if (services == null) {
                cachingConfiguration = new CachingConfiguration(null, properties);
            } else {
                ownedCacheDirectory = Files.createTempDirectory(services.temporaryDirectory(), "nxbincache.");
                cachingConfiguration = new CachingConfiguration(null, properties, ownedCacheDirectory);
            }
            store = new CachingBlobStore(blobProviderId, "Cache", store, cachingConfiguration, services);
        }
        return store;
    }

    @Override
    public void close() {
        if (ownedCacheDirectory != null) {
            try {
                FileUtils.deleteDirectory(ownedCacheDirectory.toFile());
                ownedCacheDirectory = null;
            } catch (IOException e) {
                throw new RepositoryException("Cannot delete owned blob cache directory " + ownedCacheDirectory, e);
            }
        }
    }

    @Override
    protected String getDigestAlgorithm() {
        return digestConfiguration.digestAlgorithm;
    }

}
