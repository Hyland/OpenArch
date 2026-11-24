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

import static java.util.stream.Collectors.toSet;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.hyland.openarch.common.utils.ExceptionUtils;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentSecurityException;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.security.RetentionAccessPolicy;
import com.hyland.openarch.ecm.core.api.model.PropertyNotFoundException;
import com.hyland.openarch.ecm.core.blob.BlobDispatcher.BlobDispatch;
import com.hyland.openarch.ecm.core.blob.binary.BinaryGarbageCollector;
import com.hyland.openarch.ecm.core.blob.binary.BinaryManagerStatus;
import com.hyland.openarch.ecm.core.blob.binary.BlobKeySlot;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.ecm.core.model.InternalDocument.BlobAccessor;
import com.hyland.openarch.ecm.core.model.Repository;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

/**
 * Implementation of the service managing {@link Blob}s associated to a {@link InternalDocument} or a repository.
 *
 * @since 9.2
 */
public class DocumentBlobServiceImpl implements DocumentBlobService {

    private boolean started;

    private static final Logger log = LogManager.getLogger(DocumentBlobServiceImpl.class);

    // public for tests
    public BlobDispatcher blobDispatcher;

    protected static final int BINARY_GC_TX_TIMEOUT_SEC = 86_400; // 1 day

    /**
     * Default length of the blob key prefix used to partition the key space for blob GC.
     */
    public static final int DEFAULT_GC_SLOT_PREFIX_LENGTH = 1;

    private final Supplier<BlobService> blobService;

    private final BlobDispatcher configuredDispatcher;

    private final Supplier<RepositoryService> repositories;

    private final RetentionAccessPolicy retention;

    /**
     * Length of the blob key prefix used to partition the key space for blob GC.
     */
    private final int gcSlotPrefixLength;

    public DocumentBlobServiceImpl(BlobService blobService, BlobDispatcher dispatcher,
            Supplier<RepositoryService> repositories, RetentionAccessPolicy retention) {
        this(blobService, dispatcher, repositories, retention, DEFAULT_GC_SLOT_PREFIX_LENGTH);
    }

    public DocumentBlobServiceImpl(BlobService blobService, BlobDispatcher dispatcher,
            Supplier<RepositoryService> repositories, RetentionAccessPolicy retention, int gcSlotPrefixLength) {
        Objects.requireNonNull(blobService);
        this.blobService = () -> blobService;
        configuredDispatcher = Objects.requireNonNull(dispatcher);
        this.repositories = Objects.requireNonNull(repositories);
        this.retention = Objects.requireNonNull(retention);
        BlobKeySlot.partition(gcSlotPrefixLength);
        this.gcSlotPrefixLength = gcSlotPrefixLength;
    }

    public DocumentBlobServiceImpl(Supplier<BlobService> blobService, BlobDispatcher dispatcher,
            Supplier<RepositoryService> repositories, RetentionAccessPolicy retention) {
        this(blobService, dispatcher, repositories, retention, DEFAULT_GC_SLOT_PREFIX_LENGTH);
    }

    public DocumentBlobServiceImpl(Supplier<BlobService> blobService, BlobDispatcher dispatcher,
            Supplier<RepositoryService> repositories, RetentionAccessPolicy retention, int gcSlotPrefixLength) {
        this.blobService = Objects.requireNonNull(blobService);
        configuredDispatcher = Objects.requireNonNull(dispatcher);
        this.repositories = Objects.requireNonNull(repositories);
        this.retention = Objects.requireNonNull(retention);
        BlobKeySlot.partition(gcSlotPrefixLength);
        this.gcSlotPrefixLength = gcSlotPrefixLength;
    }

    protected int getGcSlotPrefixLength() {
        return gcSlotPrefixLength;
    }

    @PostConstruct
    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        ExceptionUtils.runWithCleanup(() -> {
            blobDispatcher = configuredDispatcher;
        }, this::stop);
    }

    @PreDestroy
    public synchronized void stop() {
        if (!started) {
            return;
        }
        started = false;
        blobDispatcher = null;
    }

    protected BlobService getBlobService() {
        return Objects.requireNonNull(blobService.get());
    }

    protected RepositoryService getRepositoryService() {
        return Objects.requireNonNull(repositories.get());
    }

    protected BlobDispatcher getBlobDispatcher() {
        return blobDispatcher;
    }

    protected BlobProvider getBlobProvider(String providerId) {
        return getBlobService().getBlobProvider(providerId);
    }

    protected DocumentBlobProvider getDocumentBlobProvider(Blob blob) {
        BlobProvider blobProvider = getBlobService().getBlobProvider(blob);
        if (blobProvider instanceof DocumentBlobProvider dbp) {
            return dbp;
        }
        return null;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The {@link BlobInfo} (coming from the database) contains the blob key, which may or may not be prefixed by a blob
     * provider id.
     */
    @Override
    public Blob readBlob(BlobInfo blobInfo, InternalDocument doc, String xpath) throws IOException {
        return readBlob(blobInfo, doc, xpath, doc.getRepositoryName());
    }

    // helper used while deprecated signature below is kept
    protected Blob readBlob(BlobInfo blobInfo, InternalDocument doc, String xpath, String repositoryName) throws IOException {
        String key = blobInfo.getKey();
        if (key == null) {
            return null;
        }
        BlobProvider blobProvider = getBlobProvider(key, repositoryName);
        if (blobProvider == null) {
            throw new RepositoryException("No registered blob provider for key: " + key);
        }
        return blobProvider.readBlob(new BlobInfoContext(blobInfo, doc, xpath));
    }

    protected BlobProvider getBlobProvider(String key, String repositoryName) {
        int colon = key.indexOf(':');
        String providerId;
        if (colon < 0) {
            // no prefix, use the blob dispatcher to find the blob provider id
            providerId = getBlobDispatcher().getBlobProvider(repositoryName);
        } else {
            // use the prefix as blob provider id
            providerId = key.substring(0, colon);
        }
        return getBlobProvider(providerId);
    }

    /**
     * {@inheritDoc}
     * <p>
     * If the blob is managed and already uses the provider that's expected for this blob and document, there is no need
     * to recompute a key; the key is still marked in the provider's garbage collector, as reusing it creates a new
     * reference to a blob that no write protects. Otherwise, go through the blob provider.
     */
    @Override
    public String writeBlob(Blob blob, InternalDocument doc, String xpath) throws IOException {
        if (blob == null) {
            if (SYSFILE_BLOB.equals(xpath) && doc.isUnderRetentionOrLegalHold()) {
                RepositoryPrincipal principal = RepositoryPrincipal.getCurrent();
                boolean allowed = retention.canDeleteUndeletable(principal);
                if (!allowed) {
                    throw new DocumentSecurityException(
                            "Cannot delete blob FROM SysContent " + doc.getId() + ", it is under retention / hold");
                }
            }
            return null;
        }

        BlobDispatch dispatch = null;
        if (blob instanceof ManagedBlob managedBlob) {
            String currentProviderId = managedBlob.getProviderId();
            // is the blob non-transient, so that reusing the key is an option?
            if (!getBlobProvider(currentProviderId).isTransient()) {
                // is it something we don't have to dispatch?
                if (!blobDispatcher.getBlobProviderIds().contains(currentProviderId)) {
                    // not something we have to dispatch, reuse the key
                    String key = markKeyForReuse(managedBlob, currentProviderId);
                    if (key != null) {
                        return key;
                    }
                } else {
                    dispatch = blobDispatcher.getBlobProvider(doc, blob, xpath);
                    if (dispatch.providerId.equals(currentProviderId)) {
                        // same provider, just reuse the key
                        String key = markKeyForReuse(managedBlob, currentProviderId);
                        if (key != null) {
                            return key;
                        }
                    }
                }
            }
        }
        if (dispatch == null) {
            dispatch = blobDispatcher.getBlobProvider(doc, blob, xpath);
        }
        BlobProvider blobProvider = getBlobProvider(dispatch.providerId);
        if (blobProvider == null) {
            throw new RepositoryException("No registered blob provider with id: " + dispatch.providerId);
        }
        if (SYSFILE_BLOB.equals(xpath) && blobProvider.isRecordMode() && doc.isUnderRetentionOrLegalHold()) {
            throw new DocumentSecurityException(
                    "Cannot change blob FROM SysContent " + doc.getId() + ", it is under retention / hold");
        }
        String key = blobProvider.writeBlob(new BlobContext(blob, doc, xpath));
        if (dispatch.addPrefix) {
            key = dispatch.providerId + ':' + key;
        }
        return key;
    }

    /**
     * Marks an existing key as in use in its garbage collector, so that it can be referenced anew without being
     * written again.
     * <p>
     * Unlike a regular write, reusing a key stores a new reference to a blob that no subsequent write protects, so
     * without this mark a garbage collection whose repository scan misses the new reference (the scan is not atomic)
     * would delete a blob that is now referenced.
     *
     * @return the key to reference, or {@code null} if a garbage collection deleted the blob and it must be written
     *         again
     */
    protected String markKeyForReuse(ManagedBlob blob, String providerId) {
        String key = getBlobKeyReplacement(blob);
        BinaryGarbageCollector gc = getBlobProvider(providerId).getBinaryGarbageCollector();
        if (gc != null && !gc.markForWrite(stripBlobKeyPrefix(key))) {
            return null;
        }
        return key;
    }

    /** A key may have been replaced by an async digest computation, use the new one. */
    protected String getBlobKeyReplacement(ManagedBlob blob) {
        String key = blob.getKey();
        String prefix = null;
        int colon = key.indexOf(':');
        if (colon >= 0) {
            prefix = key.substring(0, colon);
            key = key.substring(colon + 1);
        }
        key = getBlobService().getBlobKeyReplacement(blob.getProviderId(), key);
        // keep dispatch prefix if there was one originally
        if (prefix != null) {
            key = prefix + ':' + key;
        }
        return key;
    }

    @Override
    public InputStream getConvertedStream(Blob blob, String mimeType, DocumentModel doc) throws IOException {
        DocumentBlobProvider blobProvider = getDocumentBlobProvider(blob);
        if (blobProvider == null) {
            return null;
        }
        return blobProvider.getConvertedStream((ManagedBlob) blob, mimeType, doc);
    }

    protected void freezeVersion(BlobAccessor accessor, InternalDocument doc) {
        Blob blob = accessor.getBlob();
        DocumentBlobProvider blobProvider = getDocumentBlobProvider(blob);
        if (blobProvider == null) {
            return;
        }
        try {
            Blob newBlob = blobProvider.freezeVersion((ManagedBlob) blob, doc);
            if (newBlob != null) {
                accessor.setBlob(newBlob);
            }
        } catch (IOException e) {
            throw new RepositoryException(e);
        }
    }

    @Override
    public void freezeVersion(InternalDocument doc) {
        // finds all blobs, then ask their providers if there's anything to do on check in
        doc.visitBlobs(accessor -> freezeVersion(accessor, doc));
    }

    @Override
    public void notifyChanges(InternalDocument doc, Set<String> xpaths) {
        getBlobDispatcher().notifyChanges(doc, xpaths);
    }

    @Override
    public void notifyMakeRecord(InternalDocument doc) {
        getBlobDispatcher().notifyMakeRecord(doc);
    }

    @Override
    public void notifyAfterCopy(InternalDocument doc) {
        getBlobDispatcher().notifyAfterCopy(doc);
    }

    @Override
    public void notifyBeforeRemove(InternalDocument doc) {
        getBlobDispatcher().notifyBeforeRemove(doc);
    }

    @Override
    public void notifySetRetainUntil(InternalDocument doc, Instant retainUntil) {
        updateBlob(doc, context -> context.withUpdateRetainUntil(retainUntil));
    }

    @Override
    public void notifySetLegalHold(InternalDocument doc, boolean hold) {
        updateBlob(doc, context -> context.withUpdateLegalHold(hold));
    }

    public void updateBlob(InternalDocument doc, Consumer<BlobUpdateContext> contextFiller) {
        ManagedBlob blob = getMainBlob(doc);
        if (blob == null) {
            return;
        }
        BlobProvider blobProvider = getBlobService().getBlobProvider(blob);
        if (blobProvider == null) {
            log.error("No blob provider found for blob: {}", blob::getKey);
            return;
        }
        if (!blobProvider.isRecordMode()) {
            log.debug("Blob provider of blob: {} is not in record mode", blob.getKey());
            return;
        }
        try {
            String key = stripBlobKeyPrefix(blob.getKey());
            BlobUpdateContext blobUpdateContext = new BlobUpdateContext(key);
            contextFiller.accept(blobUpdateContext);
            blobProvider.updateBlob(blobUpdateContext);
        } catch (IOException e) {
            throw new RepositoryException(e);
        }
    }

    protected ManagedBlob getMainBlob(InternalDocument doc) {
        Blob blob;
        try {
            blob = (Blob) doc.getValue(SYSFILE_BLOB);
        } catch (PropertyNotFoundException | ClassCastException e) {
            // not a standard file schema
            return null;
        }
        if (blob == null) {
            // no blob in this document
            return null;
        }
        if (blob instanceof ManagedBlob managedBlob) {
            return managedBlob;
        }
        log.error("Blob is not managed: {}", blob);
        return null;
    }

    // TODO restore to version also changes the blob

    protected String stripBlobKeyPrefix(String key) {
        int colon = key.indexOf(':');
        if (colon >= 0) {
            key = key.substring(colon + 1);
        }
        return key;
    }

    // find which GCs to use
    // only GC the binary managers to which we dispatch blobs
    protected List<BinaryGarbageCollector> getGarbageCollectors() {
        List<BinaryGarbageCollector> gcs = new LinkedList<>();
        for (String providerId : getBlobDispatcher().getBlobProviderIds()) {
            BlobProvider blobProvider = getBlobProvider(providerId);
            BinaryGarbageCollector gc = blobProvider.getBinaryGarbageCollector();
            if (gc != null) {
                gcs.add(gc);
            }
        }
        return gcs;
    }

    @Override
    public BinaryManagerStatus garbageCollectBinaries(boolean delete) {
        int prefixLength = gcSlotPrefixLength;
        if (prefixLength == 0) {
            return garbageCollectBinaries(delete, BlobKeySlot.ALL);
        }
        // full cycle over all the slots, a failing slot doesn't prevent the following ones from running
        BinaryManagerStatus globalStatus = new BinaryManagerStatus();
        RuntimeException failure = null;
        for (BlobKeySlot slot : BlobKeySlot.partition(prefixLength)) {
            try {
                globalStatus.add(garbageCollectBinaries(delete, slot));
            } catch (RuntimeException e) {
                log.error("Blob GC failed for slot {}", slot, e);
                failure = ExceptionUtils.accumulate(failure, e);
            }
        }
        if (failure != null) {
            throw failure;
        }
        globalStatus.finish();
        return globalStatus;
    }

    /**
     * Gets the prefixes of the blob keys, as stored in the repositories, that may belong to the given slot.
     * <p>
     * A stored key is either bare, or prefixed by its blob provider id and a colon ({@code providerId:key}). The
     * provider id prefix is added when dispatch selects a provider other than the repository-named fallback, or when
     * an explicit default replaces that fallback (as in record management). The provider must then be recorded with
     * the key; repository-name fallback keeps keys bare even when an override routes fulltext blobs elsewhere.
     * Both forms may coexist in the same repository (for instance blobs written before dispatch rules were configured),
     * so the slot prefix is matched both bare and after each provider id.
     *
     * @return the key prefixes, or {@code null} for all keys
     */
    private Collection<String> getMarkKeyPrefixes(BlobKeySlot slot) {
        String keyPrefix = slot.getKeyPrefix();
        if (keyPrefix == null || keyPrefix.isEmpty()) {
            // TODO optimization: for the other slot, restrict to the keys (after the provider prefix) not starting
            // with a hexadecimal digit, instead of marking from all the keys
            return null;
        }
        List<String> keyPrefixes = new ArrayList<>();
        keyPrefixes.add(keyPrefix);
        for (String providerId : getBlobDispatcher().getBlobProviderIds()) {
            keyPrefixes.add(providerId + ':' + keyPrefix);
        }
        return keyPrefixes;
    }

    @Override
    public BinaryManagerStatus garbageCollectBinaries(boolean delete, BlobKeySlot slot) {
        // do the GC in a long-running transaction to avoid timeouts
        return runInTransaction(() -> {
            List<BinaryGarbageCollector> gcs = getGarbageCollectors();
            // check whether two GCs share storage, this is not supported
            Set<String> addresses = gcs.stream().map(BinaryGarbageCollector::getStorageAddress).collect(toSet());
            if (addresses.size() < gcs.size()) {
                log.error("Several blob providers share the same storage, this is not supported, skipping garbage"
                        + " collection");
                return new BinaryManagerStatus();
            }
            // start gc
            BinaryManagerStatus globalStatus = new BinaryManagerStatus();
            List<BinaryGarbageCollector> started = new ArrayList<>();
            // GCs for which stop() has already been called (successfully or not); AbstractBlobGarbageCollector.stop()
            // always fully cleans up (including releasing the cluster lock) in its own finally block even if it
            // throws, so such a GC must not be stopped again in the catch block below
            Set<BinaryGarbageCollector> stopAttempted = new HashSet<>();
            try {
                for (BinaryGarbageCollector gc : gcs) {
                    gc.start(delete, slot);
                    started.add(gc);
                }
                BiConsumer<String, String> markerCallback = (key, repositoryName) -> {
                    BlobProvider blobProvider = getBlobProvider(key, repositoryName);
                    BinaryGarbageCollector gc = blobProvider.getBinaryGarbageCollector();
                    if (gc != null) {
                        String skey = stripBlobKeyPrefix(key);
                        gc.mark(skey);
                    } else {
                        log.error("Unknown binary manager for key: {}", key);
                    }
                };
                // in all repositories, mark referenced binaries
                Collection<String> keyPrefixes = getMarkKeyPrefixes(slot);
                RepositoryService repositoryService = getRepositoryService();
                for (String repositoryName : repositoryService.getRepositoryNames()) {
                    Repository repository = repositoryService.getRepository(repositoryName);
                    repository.markReferencedBlobs(markerCallback, keyPrefixes);
                }
                // stop gc
                for (BinaryGarbageCollector gc : gcs) {
                    stopAttempted.add(gc);
                    gc.stop(delete);
                    globalStatus.add(gc.getStatus());
                }
                globalStatus.finish();
                return globalStatus;
            } catch (RuntimeException e) {
                // don't leave any started-but-not-yet-stopped GC holding its lock forever, whether start(), the
                // marking phase, or an earlier gc.stop() in this same loop is what failed
                for (BinaryGarbageCollector gc : started) {
                    if (stopAttempted.contains(gc)) {
                        continue;
                    }
                    ExceptionUtils.runCleanup(e, () -> gc.stop(false));
                }
                throw e;
            }
        }, BINARY_GC_TX_TIMEOUT_SEC);
    }

    /**
     * Runs the given {@link Supplier} in a transaction with the given {@code timeout}.
     *
     * @since 11.1
     */
    protected <R> R runInTransaction(Supplier<R> supplier, int timeout) {
        if (TransactionHelper.isTransactionMarkedRollback()) {
            throw new RepositoryException("Cannot run supplier when current transaction is marked rollback.");
        }
        boolean txActive = TransactionHelper.isTransactionActive();
        boolean txStarted = false;
        try {
            if (txActive) {
                TransactionHelper.commitOrRollbackTransaction();
            }
            txStarted = TransactionHelper.startTransaction(timeout);
            return supplier.get();
        } finally {
            if (txStarted) {
                TransactionHelper.commitOrRollbackTransaction();
            }
            if (txActive) {
                // go back to default transaction timeout
                TransactionHelper.startTransaction();
            }
        }
    }

    @Override
    public boolean isBinariesGarbageCollectionInProgress() {
        for (BinaryGarbageCollector gc : getGarbageCollectors()) {
            if (gc.isInProgress()) {
                return true;
            }
        }
        return false;
    }

}
