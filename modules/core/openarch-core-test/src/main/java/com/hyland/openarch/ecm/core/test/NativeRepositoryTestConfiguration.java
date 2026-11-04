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
package com.hyland.openarch.ecm.core.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.util.FileSystemUtils;

import com.hyland.openarch.async.tasks.config.DefaultTaskProcessorsAutoConfiguration;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.impl.UserPrincipal;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;
import com.hyland.openarch.ecm.core.config.CoreTaskProcessorsAutoConfiguration;
import com.hyland.openarch.ecm.core.config.NativeCoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepository;
import com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepositoryDescriptor;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.runtime.api.login.LoginServiceImpl;
import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;

import com.mongodb.client.MongoDatabase;

@TestConfiguration(proxyBeanMethods = false)
@ImportAutoConfiguration({ NativeCoreServicesAutoConfiguration.class, TaskServiceAutoConfiguration.class,
        DefaultTaskProcessorsAutoConfiguration.class, CoreTaskProcessorsAutoConfiguration.class,
        NativeTestRepositoriesAutoConfiguration.class })
public class NativeRepositoryTestConfiguration {

    @Bean(destroyMethod = "close")
    OwnedStorage nativeTestStorage() throws IOException {
        return new OwnedStorage(Files.createTempDirectory("native-repository-tests-"),
                "native_repository_" + UUID.randomUUID().toString().replace("-", ""));
    }

    @Bean
    DynamicPropertyRegistrar nativeRepositoryProperties(OwnedStorage storage, Environment environment) {
        String backend = environment.getProperty("nuxeo.test.core", "mongodb");
        if (backend.isBlank() || "${nuxeo.test.core}".equals(backend)) {
            backend = "mongodb";
        }
        if (!List.of("mem", "mongodb").contains(backend)) {
            throw new IllegalArgumentException("Unsupported native repository test backend: " + backend);
        }
        String selected = backend;
        return properties -> {
            properties.add("nuxeo.test.core", () -> selected);
            properties.add("nuxeo.mongodb.dbname", storage::database);
            properties.add("nuxeo.tmp.dir", () -> storage.directory().toString());
            properties.add("nuxeo.binarystores.root", () -> storage.directory().toString());
        };
    }

    @Bean
    PrincipalFactory testPrincipals() {
        return name -> new UserPrincipal(name, List.of(),
                NativeRepositoryTest.ADMIN_USER.equals(name) || "Administrator".equals(name));
    }

    @Bean
    LoginServiceImpl loginService(PrincipalFactory principals) {
        return new LoginServiceImpl(principals);
    }

    @Bean
    BlobProviderConfiguration testBlobDefinition(BlobStoreServices services, OwnedStorage storage) {
        return new BlobProviderConfiguration("test", () -> new LocalBlobProvider(services, storage.directory()),
                Map.of("path", "blobs"));
    }

    @Bean({ "defaultBlobDefinition", "defaultBlobProvider" })
    BlobProviderConfiguration defaultBlobDefinition(BlobStoreServices services, OwnedStorage storage) {
        return new BlobProviderConfiguration("default", () -> new LocalBlobProvider(services, storage.directory()),
                Map.of("path", "default-blobs"));
    }

    private static final class OwnedStorage implements AutoCloseable {

        private final Path directory;

        private final String database;

        private OwnedStorage(Path directory, String database) {
            this.directory = directory;
            this.database = database;
        }

        Path directory() {
            return directory;
        }

        String database() {
            return database;
        }

        @Override
        public void close() throws IOException {
            FileSystemUtils.deleteRecursively(directory);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "nuxeo.test.core", havingValue = "mongodb", matchIfMissing = true)
    @ImportAutoConfiguration(RepositoryMongoDBAutoConfiguration.class)
    static class Mongo {
        @Bean(destroyMethod = "drop")
        MongoDatabase nativeTestDatabase(MongoDBConnectionService mongo, OwnedStorage storage) {
            var database = mongo.getDatabase();
            if (!storage.database().equals(database.getName())) {
                throw new IllegalStateException("Native repository tests require their owned UUID database");
            }
            return database;
        }

    }

    public static Repository mongoRepository(ObjectProvider<DBSRepositoryServices> services,
            MongoDBConnectionService mongo, ConfigurationService configurations, Environment environment) {
        return mongoRepository("test", true, services, mongo, configurations, environment);
    }

    public static Repository mongoRepository(String name, boolean isDefault, ObjectProvider<DBSRepositoryServices> services,
            MongoDBConnectionService mongo, ConfigurationService configurations, Environment environment) {
        RepositoryFactory factory = () -> {
            var descriptor = new MongoDBRepositoryDescriptor();
            descriptor.name = name;
            descriptor.isFulltextDisabled = !environment.getProperty("native.test.repository.fulltext.enabled",
                    Boolean.class, false);
            descriptor.fulltextStoredInBlob = environment.getProperty("native.test.repository.fulltext.stored-in-blob",
                    Boolean.class, false);
            return new MongoDBRepository(descriptor, services.getObject(), mongo, configurations,
                    environment.getProperty(MongoDBRepository.TRANSACTIONS_ENABLED_PROP, Boolean.class, false));
        };
        return new Repository(name, "Native MongoDB test repository", isDefault, false, factory, new PoolConfiguration());
    }

    public static Repository memoryRepository(String name, boolean isDefault,
            ObjectProvider<DBSRepositoryServices> services, Environment environment) {
        RepositoryFactory factory = () -> {
            var descriptor = new MemRepositoryDescriptor();
            descriptor.name = name;
            descriptor.isFulltextDisabled = !environment.getProperty("native.test.repository.fulltext.enabled",
                    Boolean.class, false);
            descriptor.fulltextStoredInBlob = environment.getProperty("native.test.repository.fulltext.stored-in-blob",
                    Boolean.class, false);
            return new MemRepository(descriptor, services.getObject());
        };
        return new Repository(name, "Native memory test repository", isDefault, false, factory, new PoolConfiguration());
    }
}
