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
package com.hyland.openarch.ecm.core.storage.mongodb.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSCachingRepository;
import com.hyland.openarch.ecm.core.storage.dbs.LegacyDBSCachingRepository;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryDescriptor;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepository;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

/** Explicit production MongoDB definitions. Applications replace individual repositories by their bean names. */
@AutoConfiguration
@EnableConfigurationProperties(MongoDBRepositoriesProperties.class)
@ImportAutoConfiguration({ RepositoryMongoDBAutoConfiguration.class, PubSubAutoConfiguration.class })
public class DefaultMongoDBRepositoriesAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "defaultRepository")
    Repository defaultRepository(MongoDBRepositoriesProperties properties, ObjectProvider<DBSRepositoryServices> services,
            ObjectProvider<MongoDBConnectionService> connections, ConfigurationService configurations,
            Environment environment) {
        return repository("default", DBSRepositoryDescriptor.FULLTEXT_FIELD_SIZE_LIMIT_DEFAULT, properties, services,
                connections, configurations, environment);
    }

    @Bean
    @ConditionalOnMissingBean(name = "vocabulariesRepository")
    Repository vocabulariesRepository(MongoDBRepositoriesProperties properties,
            ObjectProvider<DBSRepositoryServices> services, ObjectProvider<MongoDBConnectionService> connections,
            ConfigurationService configurations, Environment environment) {
        return repository("default_vocabularies", 131072, properties, services, connections, configurations, environment);
    }

    @Bean
    @ConditionalOnMissingBean(name = "configurationRepository")
    Repository configurationRepository(MongoDBRepositoriesProperties properties,
            ObjectProvider<DBSRepositoryServices> services, ObjectProvider<MongoDBConnectionService> connections,
            ConfigurationService configurations, Environment environment) {
        return repository("default_configuration", 131072, properties, services, connections, configurations, environment);
    }

    private Repository repository(String name, int fulltextLimit, MongoDBRepositoriesProperties properties,
            ObjectProvider<DBSRepositoryServices> services, ObjectProvider<MongoDBConnectionService> connections,
            ConfigurationService configurations, Environment environment) {
        var descriptor = properties.descriptor(name, fulltextLimit);
        boolean transactionsEnabled = environment.getProperty(MongoDBRepository.TRANSACTIONS_ENABLED_PROP, Boolean.class,
                false);
        RepositoryFactory factory;
        if ("legacy".equals(environment.getProperty("openarch.runtime.mode"))) {
            factory = () -> new LegacyDBSCachingRepository(new MongoDBRepository(descriptor), descriptor);
        } else {
            factory = () -> new DBSCachingRepository(new MongoDBRepository(descriptor, services.getObject(),
                    connections.getObject(), configurations, transactionsEnabled), descriptor);
        }
        return new Repository(name, descriptor.label, descriptor.isDefault(), descriptor.isHeadless(), factory,
                descriptor.pool);
    }
}
