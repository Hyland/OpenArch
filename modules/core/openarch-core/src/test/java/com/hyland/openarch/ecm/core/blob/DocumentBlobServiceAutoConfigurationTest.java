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

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_REPOSITORY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.binary.BinaryGarbageCollector;
import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.model.InternalDocument;

class DocumentBlobServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(
                    AutoConfigurations.of(RepositoryManagerAutoConfiguration.class, BlobServiceAutoConfiguration.class,
                            DocumentBlobServiceAutoConfiguration.class));

    @Test
    void dispatchesOverlappingRulesInSpringOrderRatherThanRegistrationOrder() {
        var document = mock(InternalDocument.class);
        when(document.getRepositoryName()).thenReturn("default");
        runner.withUserConfiguration(OrderedRules.class)
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasNotFailed();
                  var dispatcher = context.getBean(DefaultBlobDispatcher.class);
                  assertThat(dispatcher.getProviderId(document, null, "file")).isEqualTo("earlier");
              });
    }

    @Test
    void rejectsConflictingRuleTargetsWithoutOverridingTheFirstContribution() {
        runner.withBean(BlobService.class, () -> mock(BlobService.class))
              .withBean("first", BlobDispatcherRule.class, () -> new BlobDispatcherRule("default", "one"))
              .withBean("second", BlobDispatcherRule.class, () -> new BlobDispatcherRule("default", "two"))
              .run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Conflicting blob dispatch rule: default");
              });
    }

    @Test
    void acceptsRepeatedRulesWithTheSameTarget() {
        runner.withBean(BlobService.class, () -> mock(BlobService.class))
              .withBean("first", BlobDispatcherRule.class, () -> new BlobDispatcherRule("default", "same"))
              .withBean("second", BlobDispatcherRule.class, () -> new BlobDispatcherRule("default", "same"))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(context.getBean(BlobDispatcher.class).getBlobProviderIds()).containsExactly("same");
              });
    }

    @Test
    void managedKeyReuseUsesInjectedProvidersAndRetainsGarbageCollectionProtection() {
        var blobs = mock(BlobService.class);
        var provider = mock(BlobProvider.class);
        var garbageCollector = mock(BinaryGarbageCollector.class);
        var blob = mock(ManagedBlob.class);
        var document = mock(InternalDocument.class);
        when(blobs.getBlobProvider("default")).thenReturn(provider);
        when(blobs.getBlobKeyReplacement("default", "original")).thenReturn("replacement");
        when(provider.getBinaryGarbageCollector()).thenReturn(garbageCollector);
        when(garbageCollector.markForWrite("replacement")).thenReturn(true);
        when(blob.getProviderId()).thenReturn("default");
        when(blob.getKey()).thenReturn("original");
        when(document.getRepositoryName()).thenReturn("default");
        runner.withBean(BlobService.class, () -> blobs)
              .withBean(Repository.class, () -> repository("default")).run(context -> {
                  var service = context.getBean(DocumentBlobService.class);
                  assertThat(service.writeBlob(blob, document, "file")).isEqualTo("replacement");
                  verify(garbageCollector).markForWrite("replacement");
                  verify(provider, never()).writeBlob(any(BlobContext.class));
              });
    }

    @Test
    void defaultDispatchersDoNotShareRepositoryMetadataAcrossContexts() {
        var blobs = mock(BlobService.class);
        var modeRunner = runner;
        modeRunner.withBean(BlobService.class, () -> blobs).withBean(Repository.class, () -> repository("first"))
              .run(first -> modeRunner.withBean(BlobService.class, () -> blobs)
                                  .withBean(Repository.class, () -> repository("second")).run(second -> {
                                      var firstDispatcher = first.getBean(BlobDispatcher.class);
                                      var secondDispatcher = second.getBean(BlobDispatcher.class);
                                      assertThat(firstDispatcher).isNotSameAs(secondDispatcher);
                                      assertThat(firstDispatcher.getBlobProviderIds()).containsExactly("first");
                                      assertThat(secondDispatcher.getBlobProviderIds()).containsExactly("second");
                                  }));
    }

    @Test
    void usesAnApplicationDispatcherWithoutReinitializingIt() {
        var dispatcher = mock(BlobDispatcher.class);
        runner.withBean(BlobService.class, () -> mock(BlobService.class))
              .withBean(BlobDispatcher.class, () -> dispatcher).run(context -> {
                  assertThat(context.getBean(DocumentBlobServiceImpl.class).blobDispatcher).isSameAs(dispatcher);
                  verify(dispatcher, never()).initialize(any());
              });
    }

    @Test
    void configuresGarbageCollectionSlotPrefixLength() {
        runner.withPropertyValues("hxpr.blob.gc.slot.prefix.length=2")
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(context.getBean(DocumentBlobServiceImpl.class).getGcSlotPrefixLength()).isEqualTo(2);
              });
    }

    @Test
    void defaultsGarbageCollectionSlotPrefixLength() {
        runner.withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(DocumentBlobServiceImpl.class).getGcSlotPrefixLength())
                    .isEqualTo(BlobGCOptions.DEFAULT_SLOT_PREFIX_LENGTH);
        });
    }

    @Test
    void rejectsInvalidGarbageCollectionSlotPrefixLength() {
        runner.withPropertyValues("hxpr.blob.gc.slot.prefix.length=3")
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining(
                          "Invalid blob key slot prefix length: 3");
              });
    }

    @Test
    void backsOffWithoutCreatingDispatcherDependenciesForAnApplicationService() {
        var supplied = mock(DocumentBlobService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(DocumentBlobServiceAutoConfiguration.class))
                                     .withBean(DocumentBlobService.class, () -> supplied).run(context -> {
                                         assertThat(context.getBean(DocumentBlobService.class)).isSameAs(supplied);
                                         assertThat(context).doesNotHaveBean(BlobDispatcher.class);
                                     });
    }

    @Test
    void configuresGarbageCollectionDiskOptions() {
        runner.withPropertyValues("hxpr.blob.gc.disk=true", "hxpr.blob.gc.disk.max.memory=1234",
                "hxpr.blob.gc.disk.max.tmp.files=7")
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(context.getBean(DocumentBlobServiceImpl.class).getGcOptions()).isEqualTo(
                          new BlobGCOptions(1, true, 1234, 7));
              });
    }

    @Test
    void defaultsGarbageCollectionDiskOptions() {
        runner.withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(DocumentBlobServiceImpl.class).getGcOptions()).isEqualTo(BlobGCOptions.DEFAULT);
        });
    }

    @Test
    void configuresExtendedGarbageCollectionTimeout() {
        runner.withPropertyValues("hxpr.blob.gc.timeout.seconds=172800")
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(context.getBean(DocumentBlobServiceImpl.class).getGcOptions().timeoutSeconds())
                          .isEqualTo(172_800);
              });
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, -1, Integer.MIN_VALUE })
    void defaultsNonPositiveGarbageCollectionTimeout(int timeoutSeconds) {
        runner.withPropertyValues("hxpr.blob.gc.timeout.seconds=" + timeoutSeconds)
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(context.getBean(DocumentBlobServiceImpl.class).getGcOptions().timeoutSeconds())
                          .isEqualTo(BlobGCOptions.DEFAULT_TIMEOUT_SECONDS);
              });
    }

    @Test
    void rejectsInvalidGarbageCollectionDiskOptions() {
        runner.withPropertyValues("hxpr.blob.gc.disk.max.tmp.files=0")
              .withBean(BlobService.class, () -> mock(BlobService.class)).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining(
                          "Invalid blob GC disk max temporary files: 0");
              });
    }

    private static Repository repository(String name) {
        return new Repository(name, name, true, false, null, new PoolConfiguration());
    }

    @Configuration(proxyBeanMethods = false)
    static class OrderedRules {
        @Bean
        @Order(20)
        BlobDispatcherRule later() {
            return new BlobDispatcherRule(SYS_REPOSITORY + "=default", "later");
        }

        @Bean
        @Order(10)
        BlobDispatcherRule earlier() {
            return new BlobDispatcherRule(SYS_REPOSITORY + "!=other", "earlier");
        }
    }
}
