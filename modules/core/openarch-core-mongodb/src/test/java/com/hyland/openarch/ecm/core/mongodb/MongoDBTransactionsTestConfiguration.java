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
package com.hyland.openarch.ecm.core.mongodb;

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.mongodb.kv.MongoDBKeyValueStore;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepository;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;

import com.mongodb.client.MongoDatabase;

@Configuration(proxyBeanMethods = false)
@Import({ ImperativeTransactionAutoConfiguration.class, SpringRepositoryTestConfiguration.class })
@ImportAutoConfiguration({ RepositoryMongoDBAutoConfiguration.class, MongoDBTransactionsTestConfiguration.Defaults.class })
public class MongoDBTransactionsTestConfiguration {

    private final String databaseName = "integration_repository_fixture_" + UUID.randomUUID().toString().replace("-", "");

    @Bean
    DynamicPropertyRegistrar mongoProperties() {
        return properties -> {
            properties.add("nuxeo.mongodb.server", () -> System.getProperty("nuxeo.mongodb.server",
                    "mongodb://localhost:27017/?directConnection=true"));
            properties.add("nuxeo.mongodb.dbname", () -> databaseName);
        };
    }

    @Bean(destroyMethod = "drop")
    MongoDatabase ownedMongoDatabase(MongoDBConnectionService mongo) {
        var database = mongo.getDatabase();
        if (!databaseName.equals(database.getName())) {
            throw new IllegalStateException("The MongoDB fixture requires its context-owned UUID database");
        }
        return database;
    }

    @Bean
    CoreSession session(CoreSessionService sessions) {
        return sessions.createCoreSession("test", new SystemPrincipal());
    }

    @Bean
    @DependsOn("ownedMongoDatabase")
    KeyValueStoreConfiguration defaultStore(MongoDBConnectionService mongo) {
        return new KeyValueStoreConfiguration("default", () -> new MongoDBKeyValueStore(mongo),
                null, Map.of("collection", "kv"), false);
    }

    @Bean
    @DependsOn("ownedMongoDatabase")
    KeyValueStoreConfiguration transactionalStore(MongoDBConnectionService mongo) {
        return new KeyValueStoreConfiguration("transactional", () -> new MongoDBKeyValueStore(mongo),
                null, Map.of("collection", "kv"), true);
    }

    @Bean
    @DependsOn("ownedMongoDatabase")
    KeyValueStoreConfiguration otherTransactionalStore(MongoDBConnectionService mongo) {
        return new KeyValueStoreConfiguration("transactional-other", () -> new MongoDBKeyValueStore(mongo),
                null, Map.of("collection", "kv"), true);
    }

    static Repository createRepository(ObjectProvider<DBSRepositoryServices> services, MongoDBConnectionService mongo,
            ConfigurationService configurations, Environment environment) {
        boolean transactional = environment.getProperty(MongoDBRepository.TRANSACTIONS_ENABLED_PROP, Boolean.class, false);
        RepositoryFactory factory = () -> {
            var descriptor = new DBSRepositoryConfiguration();
            descriptor.name = "test";
            descriptor.isFulltextDisabled = true;
            return new MongoDBRepository(descriptor, services.getObject(), mongo, configurations, transactional);
        };
        return new Repository("test", "Integration MongoDB fixture", true, false, factory, new PoolConfiguration());
    }

    @AutoConfiguration
    static class Defaults {
        @Bean
        @DependsOn("ownedMongoDatabase")
        @ConditionalOnMissingBean(Repository.class)
        Repository repository(ObjectProvider<DBSRepositoryServices> services, MongoDBConnectionService mongo,
                ConfigurationService configurations, Environment environment) {
            return createRepository(services, mongo, configurations, environment);
        }
    }
}
