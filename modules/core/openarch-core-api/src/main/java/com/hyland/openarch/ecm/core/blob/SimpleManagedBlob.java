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
package com.hyland.openarch.ecm.core.blob;

import com.hyland.openarch.ecm.core.api.impl.blob.AbstractBlob;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import com.hyland.openarch.ecm.core.api.RepositoryException;

/**
 * Simple managed blob implementation holding just a key and delegating to its provider for implementation.
 *
 * @since 7.2
 */
public class SimpleManagedBlob extends AbstractBlob implements ManagedBlob { // NOSONAR (equals() method from AbstractBlob should be used)

    private static final long serialVersionUID = 1L;

    public final String blobProviderId;

    public final String key;

    private Long length;

    private final BlobProvider provider;

    /** Creates detached metadata; use the provider-bound constructor before accessing stored content. */
    public SimpleManagedBlob(String blobProviderId, BlobInfo blobInfo) {
        this(blobProviderId, blobInfo, null);
    }

    public SimpleManagedBlob(BlobProvider provider, BlobInfo blobInfo) {
        this(Objects.requireNonNull(provider).getBlobProviderId(), blobInfo, provider);
    }

    private SimpleManagedBlob(String blobProviderId, BlobInfo blobInfo, BlobProvider provider) {
        this.blobProviderId = blobProviderId;
        this.provider = provider;
        key = blobInfo.getKey();
        setMimeType(blobInfo.getMimeType());
        setEncoding(blobInfo.getEncoding());
        setFilename(blobInfo.getFilename());
        setDigest(blobInfo.getDigest());
        length = blobInfo.getLength();
    }

    public SimpleManagedBlob(BlobInfo blobInfo) {
        this(blobProviderIdFromKey(blobInfo.getKey()), blobInfo);
    }

    /** Returns a copy of this blob with a new key and digest. */
    public SimpleManagedBlob withKeyAndDigest(String newKey, String newDigest) {
        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey(newKey);
        blobInfo.setMimeType(mimeType);
        blobInfo.setEncoding(encoding);
        blobInfo.setFilename(filename);
        blobInfo.setLength(length);
        blobInfo.setDigest(newDigest);
        return provider == null ? new SimpleManagedBlob(blobProviderId, blobInfo) : new SimpleManagedBlob(provider, blobInfo);
    }

    @Override
    public String getProviderId() {
        return blobProviderId;
    }

    @Override
    public String getKey() {
        return key;
    }

    protected static String blobProviderIdFromKey(String key) {
        int colon = key.indexOf(':');
        if (colon < 0) {
            // no prefix
            throw new IllegalArgumentException("Invalid managed blob key: " + key);
        }
        return key.substring(0, colon);
    }

    @Override
    public InputStream getStream() throws IOException {
        return getBlobProvider().getStream(this);
    }

    BlobProvider getBlobProvider() {
        if (provider == null) {
            throw new RepositoryException("Managed blob requires a provider context");
        }
        return provider;
    }

    @Override
    public File getFile() {
        return getBlobProvider().getFile(this);
    }

    @Override
    public long getLength() {
        return length == null ? -1 : length.longValue();
    }

    public void setLength(long length) {
        this.length = length;
    }

}
