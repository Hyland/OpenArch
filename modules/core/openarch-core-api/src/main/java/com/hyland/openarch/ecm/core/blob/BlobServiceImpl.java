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

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.blob.binary.BinaryGarbageCollector;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;
import com.hyland.openarch.runtime.kv.KeyValueStoreProvider;
import com.hyland.openarch.common.xmap.registry.MapRegistry;

/**
 * Implementation of the service managing the storage and retrieval of {@link Blob}s, through internally-registered
 * {@link BlobProvider}s.
 *
 * @since 7.2
 */
public class BlobServiceImpl implements BlobService, AutoCloseable {

    private static final Logger log = LogManager.getLogger(BlobServiceImpl.class);

    protected static final String XP = "configuration";

    public static final String DEFAULT_ID = "default";

    /**
     * Blob providers whose id starts with this prefix are automatically marked transient.
     *
     * @since 10.10
     * @see BlobProvider#isTransient
     */
    public static final String TRANSIENT_ID_PREFIX = "transient";

    /** @since 11.5 */
    public static final String BLOB_KEY_REPLACEMENT_KV = "blobKeyReplacement";

    protected static final Duration BLOB_KEY_REPLACEMENT_TTL = Duration.ofHours(1);

    protected static final String BLOB_DELETION_KV = "blobToDelete";

    public static final String BLOB_DELETION_DELAY_PROP = "nuxeo.blobmanager.delete.delay";

    protected static final Duration BLOB_DELETION_DELAY_DEFAULT = Duration.ofHours(1);

    protected boolean blobProvidersInitialized;

    protected Map<String, BlobProvider> blobProviders = new ConcurrentHashMap<>();

    private final Map<String, BlobProviderConfiguration> configurations;

    private final KeyValueService keyValueService;

    private final Duration deletionDelay;

    private final Clock clock;

    private boolean closed;

    /** Legacy construction path. Native contexts provide the catalog, key/value service, and deletion policy. */
    public BlobServiceImpl() {
        configurations = null;
        keyValueService = null;
        deletionDelay = null;
        clock = Clock.systemUTC();
    }

    public BlobServiceImpl(Collection<BlobProviderConfiguration> configurations, KeyValueService keyValueService,
            Duration deletionDelay) {
        this(configurations, keyValueService, deletionDelay, Clock.systemUTC());
    }

    public BlobServiceImpl(Collection<BlobProviderConfiguration> configurations, KeyValueService keyValueService,
            Duration deletionDelay, Clock clock) {
        var byName = new HashMap<String, BlobProviderConfiguration>();
        for (BlobProviderConfiguration configuration : configurations) {
            if (byName.putIfAbsent(configuration.name(), configuration) != null) {
                throw new IllegalArgumentException("Duplicate blob provider: " + configuration.name());
            }
        }
        this.configurations = Map.copyOf(byName);
        this.keyValueService = Objects.requireNonNull(keyValueService);
        this.deletionDelay = Objects.requireNonNull(deletionDelay);
        this.clock = Objects.requireNonNull(clock);
    }

    public void start() {
        synchronized (this) {
            checkOpen();
            blobProvidersInitialized = false;
        }
    }

    public synchronized void stop() {
        RuntimeException failure = null;
        for (BlobProvider blobProvider : blobProviders.values()) {
            try {
                blobProvider.close();
            } catch (RuntimeException e) {
                if (failure == null) {
                    failure = new RepositoryException("Failed to close blob providers", e);
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        blobProviders.clear();
        blobProvidersInitialized = false;
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        stop();
    }

    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("Blob service is closed");
        }
    }

    private MapRegistry legacyRegistry() {
        return LegacyCoreApiRuntimeServices
                .extensionPointRegistry("com.hyland.openarch.ecm.core.blob.BlobService", XP)
                        .orElseThrow(() -> new IllegalStateException("No blob provider registry"));
    }

    private Optional<BlobProviderConfiguration> configuration(String id) {
        return configurations == null
                ? legacyRegistry().<BlobProviderDescriptor> getContribution(id).map(BlobServiceImpl::configuration)
                : Optional.ofNullable(configurations.get(id));
    }

    private Collection<BlobProviderConfiguration> configurations() {
        return configurations == null
                ? legacyRegistry().<BlobProviderDescriptor> getContributionValues().stream()
                                  .map(BlobServiceImpl::configuration).toList()
                : configurations.values();
    }

    private static BlobProviderConfiguration configuration(BlobProviderDescriptor descriptor) {
        Class<?> providerClass = descriptor.klass;
        String name = descriptor.name;
        return new BlobProviderConfiguration(name, () -> {
            try {
                return providerClass.asSubclass(BlobProvider.class).getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException | ClassCastException e) {
                throw new RepositoryException("Cannot create blob provider: " + name, e);
            }
        }, descriptor.properties);
    }

    // public for tests
    public synchronized void registerBlobProvider(BlobProviderDescriptor descr) {
        checkOpen();
        closeOldBlobProvider(descr.name);
        BlobProvider blobProvider = createBlobProvider(descr);
        blobProviders.put(descr.name, blobProvider);
        checkSharedStorage(descr.name, blobProvider);
    }

    public synchronized void registerBlobProvider(BlobProviderConfiguration configuration) {
        checkOpen();
        closeOldBlobProvider(configuration.name());
        BlobProvider blobProvider = createBlobProvider(configuration);
        blobProviders.put(configuration.name(), blobProvider);
        checkSharedStorage(configuration.name(), blobProvider);
    }

    /**
     * Checks whether the newly-registered blob provider shares its underlying storage with another already-registered
     * blob provider, and logs an error if so.
     * <p>
     * Several blob providers sharing the same storage is not supported: garbage collection is done independently per
     * blob provider, so a blob referenced only through one provider but physically visible through another may be
     * wrongly deleted.
     */
    protected void checkSharedStorage(String providerId, BlobProvider blobProvider) {
        BinaryGarbageCollector gc = blobProvider.getBinaryGarbageCollector();
        if (gc == null) {
            return;
        }
        String storageAddress = gc.getStorageAddress();
        for (Map.Entry<String, BlobProvider> entry : blobProviders.entrySet()) {
            if (entry.getKey().equals(providerId)) {
                continue;
            }
            BinaryGarbageCollector otherGC = entry.getValue().getBinaryGarbageCollector();
            if (otherGC != null && storageAddress.equals(otherGC.getStorageAddress())) {
                log.error(
                        "Blob providers '{}' and '{}' share the same storage ({}), this is not supported and may cause"
                                + " garbage collection to wrongly delete blobs",
                        providerId, entry.getKey(), storageAddress);
            }
        }
    }

    // public for tests
    public synchronized void unregisterBlobProvider(BlobProviderDescriptor descr) {
        checkOpen();
        closeOldBlobProvider(descr.name);
        blobProviders.remove(descr.name);
    }

    /**
     * We're about to change something about a contributed blob provider. Close the old one.
     */
    protected synchronized void closeOldBlobProvider(String id) {
        BlobProvider blobProvider = blobProviders.remove(id);
        if (blobProvider != null) {
            blobProvider.close();
        }
    }

    /**
     * Delayed blob provider creation: the blob provider initialization may require a connection that has not been
     * registered yet.
     */
    protected BlobProvider createBlobProvider(BlobProviderDescriptor descr) {
        return createBlobProvider(configuration(descr));
    }

    private BlobProvider createBlobProvider(BlobProviderConfiguration configuration) {
        BlobProvider blobProvider = Objects.requireNonNull(configuration.factory().get(),
                "Blob provider factory returned null: " + configuration.name());
        String providerId = configuration.name();
        Map<String, String> properties = new HashMap<>(configuration.properties());
        // make it transient if needed
        if (providerId.startsWith(TRANSIENT_ID_PREFIX)) {
            properties.put(BlobProviderDescriptor.TRANSIENT, "true");
        }
        try {
            blobProvider.initialize(providerId, properties);
        } catch (IOException | RuntimeException e) {
            try {
                blobProvider.close();
            } catch (RuntimeException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            if (e instanceof IOException) {
                throw new RepositoryException("Cannot initialize blob provider: " + providerId, e);
            }
            throw (RuntimeException) e;
        }
        return blobProvider;
    }

    @Override
    public synchronized BlobProvider getBlobProvider(String providerId) {
        checkOpen();
        BlobProvider blobProvider = blobProviders.get(providerId);
        if (blobProvider == null) {
            configuration(providerId)
                .ifPresent(descr -> blobProviders.put(providerId, createBlobProvider(descr)));
            return blobProviders.get(providerId);
        }
        return blobProvider;
    }

    @Override
    public synchronized BlobProvider getBlobProviderWithNamespace(String providerId, String defaultId) {
        BlobProvider blobProvider = getBlobProvider(providerId);
        if (blobProvider != null) {
            return blobProvider;
        }
        // create and register a blob provider from the "default" configuration
        BlobProviderConfiguration defaultConfiguration = configuration(defaultId)
                                                  .orElseThrow(() -> new RepositoryException(
                                                          "Missing configuration for blob provider: " + defaultId));
        // copy
        var properties = new HashMap<>(defaultConfiguration.properties());
        properties.put(BlobProviderDescriptor.NAMESPACE, providerId);
        registerBlobProvider(new BlobProviderConfiguration(providerId, defaultConfiguration.factory(), properties));
        return getBlobProvider(providerId);
    }

    @Override
    public BlobProvider getBlobProvider(Blob blob) {
        if (blob instanceof SimpleManagedBlob simple && simple.isContextBound()) {
            return simple.getContextProvider();
        }
        if (!(blob instanceof ManagedBlob managedBlob)) {
            return null;
        }
        return getBlobProvider(managedBlob.getProviderId());
    }

    @Override
    public URI getURI(Blob blob, UsageHint hint, long expirationSeconds, HttpServletRequest servletRequest) throws IOException {
        BlobProvider blobProvider = getBlobProvider(blob);
        if (blobProvider == null) {
            return null;
        }
        return blobProvider.getURI((ManagedBlob) blob, hint, expirationSeconds, servletRequest);
    }

    @Override
    public URI getURI(Blob blob, UsageHint hint, long expirationSeconds, boolean inline, HttpServletRequest servletRequest) throws IOException {
        BlobProvider blobProvider = getBlobProvider(blob);
        if (blobProvider == null) {
            return null;
        }
        return blobProvider.getURI((ManagedBlob) blob, hint, expirationSeconds, inline, servletRequest);
    }

    @Override
    public Map<String, URI> getAvailableConversions(Blob blob, UsageHint hint) throws IOException {
        BlobProvider blobProvider = getBlobProvider(blob);
        if (blobProvider == null) {
            return Collections.emptyMap();
        }
        return blobProvider.getAvailableConversions((ManagedBlob) blob, hint);
    }

    @Override
    public synchronized Map<String, BlobProvider> getBlobProviders() {
        checkOpen();
        if (!blobProvidersInitialized) {
            configurations()
                .stream()
                .filter(configuration -> !blobProviders.containsKey(configuration.name()))
                .forEach(this::registerBlobProvider);
            blobProvidersInitialized = true;
        }
        return Collections.unmodifiableMap(blobProviders);
    }

    protected KeyValueStore getBlobKeyReplacementKeyValuestore() {
        KeyValueService kvService = configurations == null ? LegacyBlobRuntimeServices.keyValues() : keyValueService;
        return kvService == null ? null : kvService.getKeyValueStore(BLOB_KEY_REPLACEMENT_KV);
    }

    @Override
    public void setBlobKeyReplacement(String blobProviderId, String key, String newKey) {
        KeyValueStore kvStore = getBlobKeyReplacementKeyValuestore();
        if (kvStore == null) {
            return;
        }
        kvStore.put(blobProviderId + ':' + key, newKey, BLOB_KEY_REPLACEMENT_TTL.getSeconds());
    }

    @Override
    public String getBlobKeyReplacement(String blobProviderId, String key) {
        KeyValueStore kvStore = getBlobKeyReplacementKeyValuestore();
        if (kvStore == null) {
            return key;
        }
        String newKey = kvStore.getString(blobProviderId + ':' + key);
        return newKey == null ? key : newKey;
    }

    protected KeyValueStore getBlobDeletionKeyValueStore() {
        KeyValueService kvService = configurations == null ? LegacyBlobRuntimeServices.keyValues() : keyValueService;
        return kvService == null ? null : kvService.getKeyValueStore(BLOB_DELETION_KV);
    }

    @Override
    public void markBlobForDeletion(String blobProviderId, String key) {
        KeyValueStore kvStore = getBlobDeletionKeyValueStore();
        if (kvStore == null) {
            return;
        }
        long now = clock.millis();
        // to mark a blob for deletion, we store in the key/value store
        // a key which is the blob provider id + ":" + the blob key
        // and a value which is an epoch time of when the marking is done
        kvStore.put(blobProviderId + ':' + key, now);
    }

    @Override
    public void deleteBlobsMarkedForDeletion() {
        KeyValueStoreProvider kvStore = (KeyValueStoreProvider) getBlobDeletionKeyValueStore();
        if (kvStore == null) {
            return;
        }
        Duration delay = configurations == null
                ? LegacyCoreApiRuntimeServices.durationProperty(BLOB_DELETION_DELAY_PROP,
                        BLOB_DELETION_DELAY_DEFAULT) : deletionDelay;
        long maxTime = Instant.now(clock).minus(delay).toEpochMilli();
        kvStore.keyStream().forEach(k -> {
            Long v = kvStore.getLong(k);
            if (v == null) {
                // already concurrently processed
                return;
            }
            if (v > maxTime) {
                log.debug(String.format("Blob marked for deletion is not old enough: %s", k));
                return;
            }
            kvStore.put(k, (String) null);
            deleteBlob(k);
        });
    }

    /**
     * Deletes a blob.
     *
     * @param k the blob provider id + ":" + the blob key
     */
    protected void deleteBlob(String k) {
        int pos = k.indexOf(':');
        if (pos == -1) {
            log.debug("Invalid key for blob marked for deletion: %s", k);
            return;
        }
        String blobProviderId = k.substring(0, pos);
        String key = k.substring(pos + 1);

        BlobProvider blobProvider = getBlobProvider(blobProviderId);
        if (blobProvider == null) {
            log.debug("Unknown blob provider for blob marked for deletion: %s", k);
            return;
        }
        if (!(blobProvider instanceof BlobStoreBlobProvider)) {
            log.debug("Invalid blob provider class: %s for blob marked for deletion: %s",
                    blobProvider.getClass().getName(), k);
            return;
        }
        BlobStore blobStore = ((BlobStoreBlobProvider) blobProvider).getStore();
        blobStore.deleteBlob(key);
    }

}
