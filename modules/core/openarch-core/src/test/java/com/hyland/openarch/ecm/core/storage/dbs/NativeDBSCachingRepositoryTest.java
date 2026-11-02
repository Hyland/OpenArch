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
package com.hyland.openarch.ecm.core.storage.dbs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.SharedMetricRegistries;

import com.hyland.openarch.runtime.api.Framework;

class NativeDBSCachingRepositoryTest {

    @Test
    void retainsContextAffinityAndRemovesOnlyItsOwnRepositoryMetrics() {
        var fixture = new NativeDBSConstructionTest.Fixture();
        var other = mock(DBSRepository.class);
        when(other.getName()).thenReturn("other");
        when(other.getServices()).thenReturn(fixture.services);
        var registry = fixture.services.metrics();
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            var first = new DBSCachingRepository(fixture.repository, descriptor());
            Set<MetricName> firstNames = Set.copyOf(registry.getMetrics().keySet());
            var second = new DBSCachingRepository(other, descriptor());
            var secondNames = new HashSet<>(registry.getMetrics().keySet());
            secondNames.removeAll(firstNames);
            assertThat(first.getServices()).isSameAs(fixture.services);
            assertThat(secondNames).isNotEmpty();
            first.shutdown();
            assertThat(registry.getMetrics().keySet()).containsExactlyInAnyOrderElementsOf(secondNames);
            second.shutdown();
            assertThat(registry.getMetrics()).isEmpty();
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void failedMetricRegistrationDoesNotRemoveAForeignGauge() {
        var fixture = new NativeDBSConstructionTest.Fixture();
        var name = MetricName.build(DBSCachingRepository.METRIC_CACHE_NAME).tagged("repository", "repo")
                             .append(MetricName.build("size"));
        Gauge<Long> foreign = () -> 42L;
        fixture.services.metrics().register(name, foreign);
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new DBSCachingRepository(fixture.repository, descriptor()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(fixture.services.metrics().getMetrics()).hasSize(1);
            assertThat(fixture.services.metrics().getMetrics().get(name)).isSameAs(foreign);
            verify(fixture.repository).shutdown();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void closesFailedInvalidatorAndBackendCandidatesAndTheirMetrics() {
        var fixture = new NativeDBSConstructionTest.Fixture();
        when(fixture.services.cluster().isEnabled()).thenReturn(true);
        when(fixture.services.cluster().getNodeId()).thenReturn("node");
        var invalidator = mock(DBSClusterInvalidator.class);
        doThrow(new IllegalStateException("subscription failed")).when(invalidator).initialize("node", "repo");
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new DBSCachingRepository(fixture.repository, descriptor(), () -> invalidator))
                    .hasMessage("subscription failed");
            verify(invalidator).close();
            verify(fixture.repository).shutdown();
            assertThat(fixture.services.metrics().getMetrics()).isEmpty();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void connectionInvalidationsUseTheInjectedNodeAndCloseTheirOwner() {
        var fixture = new NativeDBSConstructionTest.Fixture();
        when(fixture.services.cluster().isEnabled()).thenReturn(true);
        when(fixture.services.cluster().getNodeId()).thenReturn("node");
        var invalidator = mock(DBSClusterInvalidator.class);
        var sentWithNode = new AtomicBoolean();
        doAnswer(invocation -> {
            DBSInvalidationsList list = invocation.getArgument(0);
            if (list.getInvalidations().stream().anyMatch(invalidation ->
                    "node".equals(invalidation.nodeId) && invalidation.ids != null && invalidation.ids.contains("doc"))) {
                sentWithNode.set(true);
            }
            return null;
        }).when(invalidator).sendInvalidations(any());
        try (var legacy = mockStatic(Framework.class)) {
            var repository = new DBSCachingRepository(fixture.repository, descriptor(), () -> invalidator);
            var connection = repository.getConnection();
            connection.deleteStates(Set.of("doc"));
            connection.commit();
            assertThat(sentWithNode).isTrue();
            connection.close();
            repository.shutdown();
            verify(invalidator).close();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void defaultPubSubInvalidationKeepsTheSameOwnedSubscriberUntilShutdown() {
        var fixture = new NativeDBSConstructionTest.Fixture();
        when(fixture.services.cluster().isEnabled()).thenReturn(true);
        when(fixture.services.cluster().getNodeId()).thenReturn("node");
        var descriptor = descriptor();
        descriptor.clusterInvalidatorClass = DBSPubSubInvalidator.class;
        try (var legacy = mockStatic(Framework.class)) {
            var repository = new DBSCachingRepository(fixture.repository, descriptor);
            ArgumentCaptor<BiConsumer<String, String>> subscriber = ArgumentCaptor.captor();
            verify(fixture.pubSub).registerSubscriber(eq("dbs:repo"), subscriber.capture());
            repository.shutdown();
            verify(fixture.pubSub).unregisterSubscriber("dbs:repo", subscriber.getValue());
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void shutdownKeepsBothFailuresAndStillRemovesOwnedMetrics() {
        var fixture = new NativeDBSConstructionTest.Fixture();
        when(fixture.services.cluster().isEnabled()).thenReturn(true);
        var invalidator = mock(DBSClusterInvalidator.class);
        doThrow(new IllegalStateException("invalidator close failed")).when(invalidator).close();
        doThrow(new IllegalStateException("backend close failed")).when(fixture.repository).shutdown();
        try (var legacy = mockStatic(Framework.class)) {
            var repository = new DBSCachingRepository(fixture.repository, descriptor(), () -> invalidator);
            assertThatThrownBy(repository::shutdown).hasMessage("invalidator close failed")
                    .satisfies(error -> assertThat(error.getSuppressed()).extracting(Throwable::getMessage)
                            .containsExactly("backend close failed"));
            assertThat(fixture.services.metrics().getMetrics()).isEmpty();
            repository.shutdown();
            verify(invalidator).close();
            verify(fixture.repository).shutdown();
            legacy.verifyNoInteractions();
        }
    }

    private static DBSRepositoryDescriptor descriptor() {
        var descriptor = new DBSRepositoryDescriptor();
        descriptor.cacheTTL = 20L;
        descriptor.cacheMaxSize = 10000L;
        descriptor.cacheConcurrencyLevel = 16;
        return descriptor;
    }
}
