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
package com.hyland.openarch.ecm.blob;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.concurrent.atomic.AtomicReference;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.ManagedBlob;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

/** Shared document-dispatch checks for cloud blob provider integration tests. */
public final class CloudBlobDocumentTestSupport {

    private CloudBlobDocumentTestSupport() {
    }

    public static void verify(CoreSession session, BlobService blobService, boolean transactional,
            boolean managedOther, ProviderAssertions providerAssertions) {
        var id = new AtomicReference<String>();
        TransactionHelper.runInTransaction(() -> {
            var document = session.createDocumentModel("/", "cloud-document", "CloudFile");
            document.setPropertyValue("cloud-test_blob", new StringBlob("managed cloud blob"));
            document.setPropertyValue("cloud-other_blob", new StringBlob("digest cloud blob"));
            document.create();
            session.save();
            id.set(document.getId());
        });

        TransactionHelper.runInTransaction(() -> {
            var document = session.getDocument(new IdRef(id.get()));
            var managed = (ManagedBlob) document.getPropertyValue("cloud-test_blob");
            var digest = (ManagedBlob) document.getPropertyValue("cloud-other_blob");
            assertThat(managed.getProviderId()).isEqualTo("test");
            assertThat(managed.getKey()).startsWith("test:").contains("-");
            assertThat(blobContent(managed)).isEqualTo("managed cloud blob");
            assertThat(digest.getProviderId()).isEqualTo("other");
            assertOtherKey(digest, managedOther);
            assertThat(blobContent(digest)).isEqualTo("digest cloud blob");

            var testProvider = blobService.getBlobProvider("test");
            var otherProvider = blobService.getBlobProvider("other");
            providerAssertions.verify(testProvider, managed,
                    blobUri(otherProvider, digest, false), blobUri(otherProvider, digest, true));
        });

        if (!transactional) {
            TransactionHelper.runInTransaction(() -> {
                var document = session.getDocument(new IdRef(id.get()));
                var source = document.getPropertyValue("cloud-test_blob");
                document.setPropertyValue("cloud-test_blob", null);
                document.setPropertyValue("cloud-other_blob", source);
                session.save();
            });
            TransactionHelper.runInTransaction(() -> {
                var document = session.getDocument(new IdRef(id.get()));
                assertThat(document.getPropertyValue("cloud-test_blob")).isNull();
                var moved = (ManagedBlob) document.getPropertyValue("cloud-other_blob");
                assertThat(moved.getProviderId()).isEqualTo("other");
                assertOtherKey(moved, managedOther);
                assertThat(blobContent(moved)).isEqualTo("managed cloud blob");
            });
        }
    }

    private static void assertOtherKey(ManagedBlob blob, boolean managedOther) {
        if (managedOther) {
            assertThat(blob.getKey()).startsWith("other:").contains("-");
        } else {
            assertThat(blob.getKey()).isEqualTo("other:" + blob.getDigest());
        }
    }

    private static String blobContent(ManagedBlob blob) {
        try {
            return blob.getString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static URI blobUri(BlobProvider provider, ManagedBlob blob, boolean inline) {
        try {
            return provider.getURI(blob, BlobService.UsageHint.DOWNLOAD, 5000, inline, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @FunctionalInterface
    public interface ProviderAssertions {

        void verify(BlobProvider testProvider, ManagedBlob managed, URI download, URI inlineDownload);
    }
}
