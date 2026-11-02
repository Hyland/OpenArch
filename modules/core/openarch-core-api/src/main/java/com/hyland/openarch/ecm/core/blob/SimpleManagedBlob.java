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

    private final boolean contextBound;

    private final transient BlobProvider provider;

    public SimpleManagedBlob(String blobProviderId, BlobInfo blobInfo) {
        this(blobProviderId, blobInfo, null, false);
    }

    public SimpleManagedBlob(String blobProviderId, BlobInfo blobInfo, BlobProvider provider) {
        this(blobProviderId, blobInfo, Objects.requireNonNull(provider), true);
    }

    private SimpleManagedBlob(String blobProviderId, BlobInfo blobInfo, BlobProvider provider, boolean contextBound) {
        this.blobProviderId = blobProviderId;
        this.provider = provider;
        this.contextBound = contextBound;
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

    /**
     * Returns a copy of this blob with a new key and digest.
     *
     * @since 11.5
     */
    public SimpleManagedBlob withKeyAndDigest(String newKey, String newDigest) {
        BlobInfo blobInfo = new BlobInfo();
        blobInfo.setKey(newKey);
        blobInfo.setMimeType(mimeType);
        blobInfo.setEncoding(encoding);
        blobInfo.setFilename(filename);
        blobInfo.setLength(length);
        blobInfo.setDigest(newDigest);
        return new SimpleManagedBlob(blobProviderId, blobInfo, provider, contextBound);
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
        return contextBound ? getContextProvider().getStream(this) : ManagedBlob.super.getStream();
    }

    boolean isContextBound() {
        return contextBound;
    }

    BlobProvider getContextProvider() {
        if (provider == null) {
            throw new RepositoryException("Native managed blob requires a receiving provider context");
        }
        return provider;
    }

    @Override
    public File getFile() {
        return contextBound ? getContextProvider().getFile(this) : ManagedBlob.super.getFile();
    }

    @Override
    public long getLength() {
        return length == null ? -1 : length.longValue();
    }

    public void setLength(long length) {
        this.length = length;
    }

}
