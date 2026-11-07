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
package com.hyland.openarch.runtime.mongodb.quartz.config;

import java.util.Properties;

import org.quartz.SchedulerException;
import org.quartz.SchedulerFactory;
import org.quartz.impl.StdSchedulerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.quartz.NativeMongoSchedulerFactory;

@AutoConfiguration(afterName = "com.hyland.openarch.ecm.core.scheduler.config.LegacySchedulerAutoConfiguration")
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
@ConditionalOnBean(name = "legacyQuartzProperties")
public class LegacyMongoQuartzAutoConfiguration {

    @Bean
    @Lazy
    @ConditionalOnMissingBean(SchedulerFactory.class)
    SchedulerFactory compatibilitySchedulerFactory(@Qualifier("legacyQuartzProperties") Properties properties,
            ObjectProvider<MongoDBConnectionService> connections) throws SchedulerException {
        if (!"com.novemberain.quartz.mongodb.MongoDBJobStore"
                .equals(properties.getProperty("org.quartz.jobStore.class"))) {
            return new StdSchedulerFactory(properties);
        }
        String name = properties.getProperty("org.quartz.scheduler.instanceName", "Quartz");
        String database = properties.getProperty("org.quartz.jobStore.dbName");
        if (database == null || database.isBlank()) {
            throw new IllegalArgumentException("MongoDB Quartz storage requires org.quartz.jobStore.dbName");
        }
        return new NativeMongoSchedulerFactory(() -> connections.getObject().getClient().getDatabase(database),
                properties, name);
    }
}
