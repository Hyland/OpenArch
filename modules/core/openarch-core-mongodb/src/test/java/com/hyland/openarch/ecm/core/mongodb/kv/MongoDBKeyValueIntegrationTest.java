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
package com.hyland.openarch.ecm.core.mongodb.kv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStoreConfiguration;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionServiceImpl;
import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class MongoDBKeyValueIntegrationTest {

    @Test
    void commitsAndRollsBackSharedMongoDBSessionsWithoutTheLegacyRuntime() {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(
                ImperativeTransactionAutoConfiguration.class, RepositoryMongoDBAutoConfiguration.class,
                KeyValueAutoConfiguration.class))
                                      .withUserConfiguration(Stores.class)
                                      .withPropertyValues("nuxeo.mongodb.server=" + System.getProperty(
                                              "nuxeo.mongodb.server", "mongodb://localhost:27017/?directConnection=true"),
                                              "nuxeo.mongodb.dbname=integration_mongodb_kv_" + UUID.randomUUID()
                                                                                           .toString()
                                                                                           .replace("-", ""))
                                      .run(context -> {
                                          assertThat(context).hasNotFailed();
                                          var connection = context.getBean(MongoDBConnectionServiceImpl.class);
                                          connection.getDatabase().drop();
                                          try {
                                              var service = context.getBean(KeyValueService.class);
                                              var first = service.getKeyValueStore("transactional");
                                              var second = service.getKeyValueStore("transactional-other");
                                              var independent = service.getKeyValueStore("independent");
                                              assertThatThrownBy(() -> first.put("key", "outside"))
                                                      .isInstanceOf(IllegalStateException.class);
                                              TransactionHelper.runInTransaction(() -> {
                                                  first.put("key", "committed");
                                                  var session = connection.getCurrentSession();
                                                  second.put("key", "committed");
                                                  assertThat(connection.getCurrentSession()).isSameAs(session);
                                              });
                                              assertThat(connection.getCurrentSession()).isNull();
                                              TransactionHelper.runInTransaction(() -> {
                                                  assertThat(first.getString("key")).isEqualTo("committed");
                                                  assertThat(second.getString("key")).isEqualTo("committed");
                                                  first.put("key", "rolled-back");
                                                  independent.put("key", "survives-rollback");
                                                  TransactionHelper.setTransactionRollbackOnly();
                                              });
                                              assertThat(connection.getCurrentSession()).isNull();
                                              TransactionHelper.runInTransaction(() ->
                                                      assertThat(first.getString("key")).isEqualTo("committed"));
                                              assertThat(independent.getString("key")).isEqualTo("survives-rollback");
                                          } finally {
                                              connection.getDatabase().drop();
                                          }
                                      });
    }

    @Configuration(proxyBeanMethods = false)
    static class Stores {

        @Bean
        KeyValueStoreConfiguration defaultStore(MongoDBConnectionService connection) {
            return new KeyValueStoreConfiguration("default", () -> new MongoDBKeyValueStore(connection));
        }

        @Bean
        KeyValueStoreConfiguration transactionalStore(MongoDBConnectionService connection) {
            return new KeyValueStoreConfiguration("transactional", () -> new MongoDBKeyValueStore(connection),
                    null, Map.of(), true);
        }

        @Bean
        KeyValueStoreConfiguration otherTransactionalStore(MongoDBConnectionService connection) {
            return new KeyValueStoreConfiguration("transactional-other", () -> new MongoDBKeyValueStore(connection),
                    null, Map.of(), true);
        }
    }
}
