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

import com.hyland.openarch.ecm.core.utils.BlobUtils;

/**
 * Stores every written blob under a new random key, even a managed blob, unlike {@link KeyStrategyManaged} which keeps
 * the key of a managed blob. So a stored blob is never overwritten by a later write, e.g. of another blob that has the
 * same key in its own blob provider.
 * <p>
 * Meant for transient blob providers (e.g. the upload one): blobs are not de-duplicated, and a written blob can only be
 * addressed by the key returned by the write, not derived from its {@link BlobContext} (e.g. by
 * {@link BlobStore#deleteBlob(BlobContext)}).
 */
public class KeyStrategyRandom implements KeyStrategy {

    @Override
    public boolean useDeDuplication() {
        return false;
    }

    @Override
    public String getDigestFromKey(String key) {
        return null;
    }

    @Override
    public BlobWriteContext getBlobWriteContext(BlobContext blobContext) {
        String key = BlobUtils.randomString();
        return new BlobWriteContext(blobContext, null, () -> key, this);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof KeyStrategyRandom;
    }

    @Override
    public int hashCode() {
        return KeyStrategyRandom.class.hashCode();
    }

}
