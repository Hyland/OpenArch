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

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mem.MemRepository;
import com.hyland.openarch.ecm.core.storage.mem.MemRepositoryDescriptor;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

@AutoConfiguration
public class NativeTestRepositoriesAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "nuxeo.test.core", havingValue = "mem")
    static class Memory {
        @Bean
        @ConditionalOnMissingBean(Repository.class)
        Repository repository(ObjectProvider<DBSRepositoryServices> services, Environment environment) {
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "test";
                descriptor.isFulltextDisabled = !environment.getProperty("native.test.repository.fulltext.enabled",
                        Boolean.class, false);
                descriptor.fulltextStoredInBlob = environment.getProperty(
                        "native.test.repository.fulltext.stored-in-blob", Boolean.class, false);
                return new MemRepository(descriptor, services.getObject());
            };
            return new Repository("test", "Native memory test repository", true, false, factory, new PoolConfiguration());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "nuxeo.test.core", havingValue = "mongodb", matchIfMissing = true)
    static class Mongo {
        @Bean
        @DependsOn("nativeTestDatabase")
        @ConditionalOnMissingBean(Repository.class)
        Repository repository(ObjectProvider<DBSRepositoryServices> services, MongoDBConnectionService mongo,
                ConfigurationService configurations, Environment environment) {
            return NativeRepositoryTestConfiguration.mongoRepository(services, mongo, configurations, environment);
        }
    }
}
