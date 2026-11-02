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
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * A simple blob provider storing blobs on the local filesystem.
 *
 * @since 11.1
 */
public class LocalBlobProvider extends BlobStoreBlobProvider {

    private static final Logger log = LogManager.getLogger(LocalBlobProvider.class);

    protected LocalBlobStoreConfiguration config;

    private final Path dataDirectory;

    public LocalBlobProvider() {
        dataDirectory = null;
    }

    public LocalBlobProvider(BlobStoreServices services, Path dataDirectory) {
        super(services);
        this.dataDirectory = Objects.requireNonNull(dataDirectory);
    }

    @Override
    protected BlobStore getBlobStore(String blobProviderId, Map<String, String> properties) throws IOException {
        config = dataDirectory == null ? new LocalBlobStoreConfiguration(properties)
                : new LocalBlobStoreConfiguration(properties, dataDirectory);
        log.debug("Registering blob provider '{}' using directory: {}", blobProviderId, config.storageDir.getParent());
        KeyStrategy keyStrategy = getKeyStrategy();
        PathStrategy pathStrategy;
        if (keyStrategy.useDeDuplication()) {
            pathStrategy = new PathStrategySubDirs(config.storageDir, config.descriptor.depth);
        } else {
            pathStrategy = new PathStrategyFlat(config.storageDir);
        }
        BlobStore store = newBlobStore(blobProviderId, "File", keyStrategy, pathStrategy);
        if (isTransactional()) {
            PathStrategy transientPathStrategy = new PathStrategyFlat(config.tmpDir);
            BlobStore transientStore = new LocalBlobStore(blobProviderId + ":tmp", "File_tmp", keyStrategy,
                    transientPathStrategy, services);
            store = new TransactionalBlobStore(blobProviderId, store, transientStore, services);
        }
        return store;
    }

    protected BlobStore newBlobStore(String blobProviderId, String name, KeyStrategy keyStrategy,
            PathStrategy pathStrategy) {
        return new LocalBlobStore(blobProviderId, name, keyStrategy, pathStrategy, services);
    }

    @Override
    public void close() {
        // nothing to do
    }

    @Override
    protected String getDigestAlgorithm() {
        return config.digestConfiguration.digestAlgorithm;
    }

    public Path getStorageDir() {
        return config.storageDir;
    }

}
