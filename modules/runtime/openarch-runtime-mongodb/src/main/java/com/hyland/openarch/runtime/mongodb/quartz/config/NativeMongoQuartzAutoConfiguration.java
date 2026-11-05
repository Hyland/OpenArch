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

import java.util.Map;
import java.util.Properties;

import org.quartz.SchedulerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import com.hyland.openarch.runtime.mongodb.MongoDBConnectionService;
import com.hyland.openarch.runtime.mongodb.config.RepositoryMongoDBAutoConfiguration;
import com.hyland.openarch.runtime.mongodb.quartz.NativeMongoSchedulerFactory;

@AutoConfiguration(after = RepositoryMongoDBAutoConfiguration.class,
        beforeName = "com.hyland.openarch.ecm.core.scheduler.config.SchedulerAutoConfiguration")
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
public class NativeMongoQuartzAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(SchedulerFactory.class)
    public SchedulerFactory nativeMongoSchedulerFactory(MongoDBConnectionService mongo, Environment environment) {
        var properties = new Properties();
        properties.putAll(Binder.get(environment)
                .bind("spring.quartz.properties", Bindable.mapOf(String.class, String.class)).orElse(Map.of()));
        String name = environment.getProperty("spring.quartz.scheduler-name",
                properties.getProperty("org.quartz.scheduler.instanceName", "Quartz"));
        return new NativeMongoSchedulerFactory(mongo, properties, name);
    }
}
