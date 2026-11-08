/*
 * (C) Copyright 2025-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_NAME;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_PARENT_ID;

import java.util.ArrayList;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ContextConfiguration;

import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;

import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Indexes;

@ContextConfiguration(classes = TestMongoDBIndexMigration.OldIndex.class)
public class TestMongoDBIndexMigration extends AbstractMongoDBTest {

    @Test
    public void testMigration() {
        assertNotNull(session);
        Document keys = new Document(SYS_PARENT_ID, 1).append(SYS_NAME, 1);
        var indexes = mongoService.getDatabase().getCollection("test").listIndexes();
        Document migrated = indexes.into(new ArrayList<>()).stream()
                .filter(index -> keys.equals(index.get("key"))).findFirst().orElseThrow();
        assertEquals(true, migrated.getBoolean("unique"));
        assertEquals(new Document(SYS_PARENT_ID, new Document("$exists", true)), migrated.get("partialFilterExpression"));
    }

    @Configuration(proxyBeanMethods = false)
    static class OldIndex {
        @Bean
        Repository repository(MongoDatabase ownedMongoDatabase, ObjectProvider<DBSRepositoryServices> services,
                MongoDBConnectionService mongo, ConfigurationService configurations, Environment environment) {
            ownedMongoDatabase.getCollection("test").createIndex(Indexes.ascending(SYS_PARENT_ID, SYS_NAME));
            return MongoDBTransactionsTestConfiguration.createRepository(services, mongo, configurations,
                    environment);
        }
    }
}
