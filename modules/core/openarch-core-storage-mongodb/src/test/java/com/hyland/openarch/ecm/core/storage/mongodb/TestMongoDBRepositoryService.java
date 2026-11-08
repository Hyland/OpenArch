/*
 * (C) Copyright 2019-2026 Hyland (https://www.hyland.com/).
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

import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryConfiguration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.config.RepositoryManagerAutoConfiguration;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.config.ConfigurationService;

public class TestMongoDBRepositoryService {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Settings.class)
            .withConfiguration(AutoConfigurations.of(RepositoryManagerAutoConfiguration.class));

    protected void check(ApplicationContextRunner configuration, String label) {
        configuration.run(context -> {
            var descriptor = context.getBean(DBSRepositoryConfiguration.class);
            assertEquals("testmongo", descriptor.name);
            assertEquals(label, descriptor.label);
            assertTrue(descriptor.isFulltextSearchDisabled());
            var manager = context.getBean(RepositoryManager.class);
            assertEquals(1, manager.getRepositoryNames().size());
            Repository repository = manager.getRepository("testmongo");
            assertNotNull(repository);
            assertEquals(label, repository.getLabel());
        });
    }

    @Test
    public void testService() {
        check(runner, "1");
    }

    @Test
    public void testPropertyOverride() {
        check(runner.withPropertyValues("test.repository.label=2"), "2");
    }

    @Configuration(proxyBeanMethods = false)
    static class Settings {
        @Bean
        DBSRepositoryConfiguration repositoryConfiguration(Environment environment) {
            var descriptor = new DBSRepositoryConfiguration();
            descriptor.name = "testmongo";
            descriptor.label = environment.getProperty("test.repository.label", "1");
            descriptor.isFulltextDisabled = true;
            return descriptor;
        }

        @Bean
        Repository repository(DBSRepositoryConfiguration descriptor, ObjectProvider<DBSRepositoryServices> services,
                ObjectProvider<MongoDBConnectionService> mongo, ObjectProvider<ConfigurationService> configurations) {
            return new Repository(descriptor.name, descriptor.label, true, false,
                    () -> new MongoDBRepository(descriptor, services.getObject(), mongo.getObject(),
                            configurations.getObject(), false), new PoolConfiguration());
        }
    }
}
