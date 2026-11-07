/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static com.hyland.openarch.ecm.core.schema.TypeServiceImpl.CONFIG_TYPES;
import static com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepository.MONGODB_ID;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ContextConfiguration;
import com.hyland.openarch.common.utils.FileUtils;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepository;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import org.skyscreamer.jsonassert.JSONAssert;

import java.io.UncheckedIOException;
import tools.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

@ContextConfiguration(classes = TestConfigTypesMigration.MongoSeed.class)
public class TestConfigTypesMigration extends SpringRepositoryTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String OLD_TYPES = "config/types-before-migration.json";

    private static final String NEW_TYPES = "config/types-after-migration.json";

    private static String readFile(String filename) {
        File file = FileUtils.getResourceFileFromContext(filename);
        try {
            return new String(Files.readAllBytes(file.toPath()), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "nuxeo.test.core", havingValue = "mongodb", matchIfMissing = true)
    static class MongoSeed {
        @Bean
        @DependsOn("nativeTestDatabase")
        InitializingBean oldContentModel(MongoDBConnectionService mongo) {
            return () -> {
                MongoCollection<Document> config = mongo.getDatabase().getCollection("test.config");
                Bson filter = Filters.eq(MONGODB_ID, CONFIG_TYPES);
                config.replaceOne(filter, Document.parse(readFile(OLD_TYPES)), new ReplaceOptions().upsert(true));
            };
        }

        @Bean
        @DependsOn("oldContentModel")
        Repository seededRepository(ObjectProvider<DBSRepositoryServices> services, MongoDBConnectionService mongo,
                ConfigurationService configurations, Environment environment) {
            return SpringRepositoryTestConfiguration.mongoRepository(services, mongo, configurations, environment);
        }
    }

    @Test
    public void testMigration() throws Exception {
        assumeTrue(repositoryService.getRepository("test") instanceof MongoDBRepository,
                "The old persisted configuration is seeded and migrated only on MongoDB");
        SchemaManager schemaManager = session.getSchemaManager();
        Map<String, Object> map = schemaManager.toMap();
        String actual = MAPPER.writeValueAsString(map);
        String expected = readFile(NEW_TYPES);
        JSONAssert.assertEquals(actual, expected, actual, true);
    }

}
