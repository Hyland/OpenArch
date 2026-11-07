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
package com.hyland.openarch.ecm.core.storage.mongodb;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

class NativeMongoDBConstructionTest {

    @ParameterizedTest
    @ValueSource(strings = { "repository", "connection", "configuration" })
    void missingOwnersFailBeforeAcquiringMongoResources(String missing) {
        var fixture = new Fixture();
        var descriptor = new MongoDBRepositoryDescriptor();
        descriptor.name = "native";
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> new MongoDBRepository(descriptor,
                    missing.equals("repository") ? null : fixture.services,
                    missing.equals("connection") ? null : fixture.connections,
                    missing.equals("configuration") ? null : fixture.configurations, false))
                    .isInstanceOf(NullPointerException.class);
            verifyNoInteractions(fixture.connections, fixture.configurations, fixture.client);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void failedCandidateReleasesItsConfigurationRegistrationButNotItsBorrowedClient() {
        var fixture = new Fixture();
        when(fixture.client.startSession()).thenThrow(new IllegalStateException("client session failed"));
        doThrow(new IllegalStateException("cleanup failed")).when(fixture.configurations)
                                                          .unregisterConfigurationServiceIO("native");
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(fixture::create).hasMessage("client session failed")
                    .satisfies(error -> org.assertj.core.api.Assertions.assertThat(error.getSuppressed())
                            .extracting(Throwable::getMessage).containsExactly("cleanup failed"));
            verify(fixture.configurations).unregisterConfigurationServiceIO("native");
            verify(fixture.client, never()).close();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void rejectedConfigurationRegistrationDoesNotRemoveAnotherOwner() {
        var fixture = new Fixture();
        doThrow(new IllegalStateException("already registered")).when(fixture.configurations)
                .registerConfigurationServiceIO(eq("native"), any());
        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(fixture::create).hasMessage("already registered");
            verify(fixture.configurations, never()).unregisterConfigurationServiceIO("native");
            verify(fixture.client, never()).close();
            legacy.verifyNoInteractions();
        }
    }

    static class Fixture {
        final MongoDBConnectionService connections = mock(MongoDBConnectionService.class);
        final MongoClient client = mock(MongoClient.class);
        final MongoDatabase database = mock(MongoDatabase.class);
        final ConfigurationService configurations = mock(ConfigurationService.class);
        final DBSRepositoryServices services = mock(DBSRepositoryServices.class);

        Fixture() {
            when(connections.getClient()).thenReturn(client);
            when(connections.getDatabase()).thenReturn(database);
            when(database.getCollection(any())).thenAnswer(invocation -> mock(MongoCollection.class));
        }

        MongoDBRepository create() {
            var descriptor = new MongoDBRepositoryDescriptor();
            descriptor.name = "native";
            return new MongoDBRepository(descriptor, services, connections, configurations, false);
        }
    }
}
