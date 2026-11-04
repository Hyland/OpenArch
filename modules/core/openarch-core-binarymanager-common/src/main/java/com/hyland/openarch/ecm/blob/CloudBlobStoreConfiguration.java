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
package com.hyland.openarch.ecm.blob;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;

import org.apache.commons.io.FileUtils;

import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;
import com.hyland.openarch.ecm.core.blob.AbstractBlobStoreConfiguration;
import com.hyland.openarch.ecm.core.blob.CachingConfiguration;
import com.hyland.openarch.ecm.core.blob.DigestConfiguration;

/**
 * Abstract blob store configuration for cloud providers.
 *
 * @since 11.1
 */
public abstract class CloudBlobStoreConfiguration extends AbstractBlobStoreConfiguration {

    public static final String DIRECTDOWNLOAD_EXPIRE_PROPERTY = "directdownload.expire";

    public static final long DEFAULT_DIRECTDOWNLOAD_EXPIRE = 60L * 60L; // 1h

    public static final String DIRECTUPLOAD_EXPIRE_PROPERTY = "directupload.expire";

    public static final long DEFAULT_DIRECTUPLOAD_EXPIRE = 60L * 60L; // 1h

    public static final String DIGEST_ALGORITHM_PROPERTY = "digest";

    public final DigestConfiguration digestConfiguration;

    public final CachingConfiguration cachingConfiguration;

    public final long directDownloadExpire;

    public final long directUploadExpire;

    private final Path ownedCacheDirectory;

    protected CloudBlobStoreConfiguration(String systemPropertyPrefix, Map<String, String> properties) throws IOException {
        this(systemPropertyPrefix, properties, LegacyCoreApiRuntimeServices::property, null);
    }

    protected CloudBlobStoreConfiguration(String systemPropertyPrefix, Map<String, String> properties,
            Function<String, String> deploymentProperties, Path temporaryDirectory) throws IOException {
        super(systemPropertyPrefix, properties, deploymentProperties);

        digestConfiguration = new DigestConfiguration(systemPropertyPrefix, properties, deploymentProperties);
        ownedCacheDirectory = temporaryDirectory == null ? null
                : Files.createTempDirectory(temporaryDirectory, "nxbincache.");
        Path cache = ownedCacheDirectory == null ? LegacyCoreApiRuntimeServices.createTempDirectory("nxbincache.")
                : ownedCacheDirectory;
        try {
            cachingConfiguration = new CachingConfiguration(systemPropertyPrefix, properties, cache,
                    deploymentProperties);
            directDownloadExpire = parseDirectDownloadExpire();
            directUploadExpire = parseDirectUploadExpire();
        } catch (RuntimeException | Error failure) {
            try {
                closeCache();
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    protected void closeCache() throws IOException {
        if (ownedCacheDirectory != null) {
            FileUtils.deleteDirectory(ownedCacheDirectory.toFile());
        }
    }

    protected long parseDirectDownloadExpire() {
        long expire = getLongProperty(DIRECTDOWNLOAD_EXPIRE_PROPERTY);
        if (expire < 0) {
            expire = DEFAULT_DIRECTDOWNLOAD_EXPIRE;
        }
        return expire;
    }

    protected long parseDirectUploadExpire() {
        long expire = getLongProperty(DIRECTUPLOAD_EXPIRE_PROPERTY);
        if (expire < 0) {
            expire = DEFAULT_DIRECTUPLOAD_EXPIRE;
        }
        return expire;
    }
}
