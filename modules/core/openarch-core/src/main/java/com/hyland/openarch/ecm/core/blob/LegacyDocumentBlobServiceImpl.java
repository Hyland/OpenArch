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

import com.hyland.openarch.ecm.core.blob.BlobDispatcherDescriptor;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.common.xmap.registry.SingleRegistry;

/** Provides Framework services and dispatcher contributions for legacy blob-service construction. */
public class LegacyDocumentBlobServiceImpl extends DocumentBlobServiceImpl {

    public LegacyDocumentBlobServiceImpl() {
    }

    @Override
    protected BlobService getBlobService() {
        return Framework.getService(BlobService.class);
    }

    @Override
    protected RepositoryService getRepositoryService() {
        return Framework.getService(RepositoryService.class);
    }

    @Override
    protected BlobDispatcher getLegacyDispatcher() {
        SingleRegistry registry = Framework.getRuntime().getComponentManager()
                .<SingleRegistry> getExtensionPointRegistry("com.hyland.openarch.ecm.core.blob.DocumentBlobService", XP)
                .orElseThrow(() -> new IllegalStateException("No document blob dispatcher registry"));
        return registry.<BlobDispatcherDescriptor> getContribution()
                .map(BlobDispatcherDescriptor::getBlobDispatcher)
                .orElse(DEFAULT_BLOB_DISPATCHER);
    }
}
