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
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

@TestConfiguration(proxyBeanMethods = false)
public class NativeVocabularyRepositoryTestConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "nuxeo.test.core", havingValue = "mem")
    static class Memory {
        @Bean
        Repository repository(ObjectProvider<DBSRepositoryServices> services, Environment environment) {
            return NativeRepositoryTestConfiguration.memoryRepository("test", true, services, environment);
        }

        @Bean
        Repository vocabularyRepository(ObjectProvider<DBSRepositoryServices> services, Environment environment) {
            return NativeRepositoryTestConfiguration.memoryRepository("test_vocabularies", false, services, environment);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "nuxeo.test.core", havingValue = "mongodb", matchIfMissing = true)
    static class Mongo {
        @Bean
        @DependsOn("nativeTestDatabase")
        Repository repository(ObjectProvider<DBSRepositoryServices> services, MongoDBConnectionService mongo,
                ConfigurationService configurations, Environment environment) {
            return NativeRepositoryTestConfiguration.mongoRepository(services, mongo, configurations, environment);
        }

        @Bean
        @DependsOn("nativeTestDatabase")
        Repository vocabularyRepository(ObjectProvider<DBSRepositoryServices> services, MongoDBConnectionService mongo,
                ConfigurationService configurations, Environment environment) {
            return NativeRepositoryTestConfiguration.mongoRepository("test_vocabularies", false, services, mongo,
                    configurations, environment);
        }
    }
}
