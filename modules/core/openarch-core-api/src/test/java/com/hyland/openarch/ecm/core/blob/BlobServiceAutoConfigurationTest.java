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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.blob.config.BlobDeletionProperties;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.binary.BinaryGarbageCollector;
import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueServiceImpl;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.MemKeyValueStore;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class BlobServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(KeyValueAutoConfiguration.class, BlobServiceAutoConfiguration.class));

    @Test
    void configuresMarkLifetimeOnLazyWriterProvidersWithoutStartingGarbageCollection() {
        var provider = mock(BlobProvider.class);
        var gc = mock(BinaryGarbageCollector.class);
        when(provider.getBinaryGarbageCollector()).thenReturn(gc);
        runner.withPropertyValues("hxpr.blob.gc.timeout.seconds=172800")
              .withBean(BlobProviderConfiguration.class,
                      () -> new BlobProviderConfiguration("default", () -> provider, Map.of()))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  context.getBean(BlobService.class).getBlobProvider("default");
                  verify(gc).setOptions(new BlobGCOptions(1, false, 64L * 1024 * 1024, 1024, 172_800));
              });
    }

    @Test
    void createsProvidersLazilyAndCopiesNamespacedAndTransientProperties() {
        var creations = new AtomicInteger();
        runner.withBean(BlobProviderConfiguration.class, () -> new BlobProviderConfiguration("default", () -> {
            creations.incrementAndGet();
            return new DummyBlobProvider();
        }, Map.of("kind", "main"))).run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(BlobService.class);
            assertThat(service.getInitializedBlobProviders()).isEmpty();
            assertThat(creations).hasValue(0);
            BlobProvider base = service.getBlobProvider("default");
            var snapshot = service.getInitializedBlobProviders();
            assertThat(snapshot).containsExactlyEntriesOf(Map.of("default", base));
            assertThatThrownBy(snapshot::clear).isInstanceOf(UnsupportedOperationException.class);
            BlobProvider namespaced = service.getBlobProviderWithNamespace("other", "default");
            BlobProvider transientProvider = service.getBlobProviderWithNamespace("transient-test", "default");
            assertThat(service.getBlobProvider("default")).isSameAs(base);
            assertThat(namespaced).isNotSameAs(base);
            assertThat(namespaced.getProperties()).containsEntry("namespace", "other").containsEntry("kind", "main");
            assertThat(base.getProperties()).doesNotContainKey("namespace").doesNotContainKey("transient");
            assertThat(transientProvider.isTransient()).isTrue();
            String key = base.writeBlob(new StringBlob("integration content"));
            var info = new BlobInfo();
            info.setKey(key);
            assertThat(base.readBlob(info).getString()).isEqualTo("integration content");
            assertThatThrownBy(() -> namespaced.readBlob(info)).isInstanceOf(IOException.class);
            assertThat(creations).hasValue(3);
            assertThat(snapshot).hasSize(1);
            assertThat(service.getInitializedBlobProviders()).containsExactlyInAnyOrderEntriesOf(
                    Map.of("default", base, "other", namespaced, "transient-test", transientProvider));
        });
    }

    @Test
    void usesTheInjectedKeyValueServiceForReplacementMappings() {
        runner.run(context -> {
            var service = context.getBean(BlobService.class);
            assertThat(service.getBlobKeyReplacement("provider", "old")).isEqualTo("old");
            service.setBlobKeyReplacement("provider", "old", "new");
            assertThat(service.getBlobKeyReplacement("provider", "old")).isEqualTo("new");
        });
    }

    @Test
    void bindsTheExistingCompoundDelaySyntaxWithoutGlobalConversionChanges() {
        runner.withPropertyValues("nuxeo.blobmanager.delete.delay=1h30m").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(BlobDeletionProperties.class).getDelay()).isEqualTo(Duration.ofMinutes(90));
        });
    }

    @Test
    void deletesAtTheExactConfiguredAgeButNotBeforeIt() {
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC);
        var deleted = new ArrayList<String>();
        var keyValues = new KeyValueServiceImpl(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        try {
            var service = new BlobServiceImpl(List.of(), keyValues, Duration.ofMinutes(2), clock) {
                @Override
                protected void deleteBlob(String key) {
                    deleted.add(key);
                }
            };
            try {
                var store = keyValues.getKeyValueStore("blobToDelete");
                long threshold = clock.millis() - Duration.ofMinutes(2).toMillis();
                store.put("provider:older", threshold - 1);
                store.put("provider:at-threshold", threshold);
                store.put("provider:newer", threshold + 1);
                service.deleteBlobsMarkedForDeletion();
                assertThat(deleted).containsExactlyInAnyOrder("provider:older", "provider:at-threshold");
                assertThat(store.getLong("provider:newer")).isEqualTo(threshold + 1);
            } finally {
                service.stop();
            }
        } finally {
            keyValues.stop();
        }
    }

    @Test
    void closesEveryCreatedProviderOnceEvenIfAnotherCloseFails() throws Exception {
        BlobProvider first = mock(BlobProvider.class);
        BlobProvider second = mock(BlobProvider.class);
        var firstFailure = new IllegalStateException("first close failure");
        var secondFailure = new IllegalStateException("second close failure");
        doThrow(firstFailure).when(first).close();
        doThrow(secondFailure).when(second).close();
        var keyValues = new KeyValueServiceImpl(
                List.of(new KeyValueStoreConfiguration("default", MemKeyValueStore::new)));
        try {
            var service = new BlobServiceImpl(List.of(
                    new BlobProviderConfiguration("first", () -> first, Map.of()),
                    new BlobProviderConfiguration("second", () -> second, Map.of())), keyValues, Duration.ofHours(1));
            try {
                service.getBlobProviders();
                assertThatThrownBy(service::stop).isInstanceOf(RepositoryException.class)
                        .hasMessage("Failed to close blob providers").satisfies(error -> {
                            assertThat(error.getCause()).isIn(firstFailure, secondFailure);
                            assertThat(error.getSuppressed()).containsExactly(
                                    error.getCause() == firstFailure ? secondFailure : firstFailure);
                        });
                assertThat(firstFailure.getSuppressed()).isEmpty();
                assertThat(secondFailure.getSuppressed()).isEmpty();
                assertThat(service.blobProviders).isEmpty();
                service.stop();
                verify(first, times(1)).close();
                verify(second, times(1)).close();
            } finally {
                service.stop();
            }
        } finally {
            keyValues.stop();
        }
    }

    @Test
    void closesAProviderWhoseInitializationFailsWithoutCachingIt() throws Exception {
        BlobProvider provider = mock(BlobProvider.class);
        doThrow(new IOException("initialization failure")).when(provider).initialize("broken", Map.of());
        runner.withBean(BlobProviderConfiguration.class,
                () -> new BlobProviderConfiguration("broken", () -> provider, Map.of())).run(context -> {
                    assertThatThrownBy(() -> context.getBean(BlobService.class).getBlobProvider("broken"))
                            .isInstanceOf(RuntimeException.class).hasMessageContaining("broken");
                });
        verify(provider, times(1)).close();
    }

    @Test
    void rejectsDuplicateProviderNames() {
        var definition = new BlobProviderConfiguration("duplicate", DummyBlobProvider::new, Map.of());
        runner.withBean("first", BlobProviderConfiguration.class, () -> definition)
              .withBean("second", BlobProviderConfiguration.class, () -> definition).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate blob provider");
              });
    }

    @Test
    void closesProvidersWithTheContext() {
        BlobProvider provider = mock(BlobProvider.class);
        var service = new AtomicReference<BlobService>();
        runner.withBean(BlobProviderConfiguration.class,
                () -> new BlobProviderConfiguration("provider", () -> provider, Map.of())).run(context -> {
                    service.set(context.getBean(BlobService.class));
                    assertThat(service.get()).isNotInstanceOf(AutoCloseable.class);
                    service.get().getBlobProvider("provider");
                });
        verify(provider, times(1)).close();
    }

    @Test
    void missingSuppliedStoresFailInsteadOfSilentlyDiscardingDeletionAndReplacementWrites() {
        var service = new BlobServiceImpl(List.of(), mock(KeyValueService.class), Duration.ofHours(1));
        try {
            assertThatThrownBy(() -> service.markBlobForDeletion("default", "key"))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> service.setBlobKeyReplacement("default", "old", "new"))
                    .isInstanceOf(NullPointerException.class);
        } finally {
            service.stop();
        }
    }
}
