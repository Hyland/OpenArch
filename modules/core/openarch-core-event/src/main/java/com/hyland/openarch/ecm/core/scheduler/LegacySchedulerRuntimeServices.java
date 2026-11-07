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
package com.hyland.openarch.ecm.core.scheduler;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;

import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.util.PropertyPlaceholderHelper;

/** Loads compatibility Quartz defaults from the receiving Spring configuration. */
public final class LegacySchedulerRuntimeServices {

    private LegacySchedulerRuntimeServices() {
    }

    public static Properties quartzProperties(Environment environment) throws IOException {
        var properties = new Properties();
        if (environment.getProperty("com.hyland.openarch.runtime.testing", Boolean.class, false)) {
            properties.setProperty("org.quartz.scheduler.instanceName", "Quartz");
            properties.setProperty("org.quartz.scheduler.threadName", "Quartz_Scheduler");
            properties.setProperty("org.quartz.scheduler.instanceId", "NON_CLUSTERED");
            properties.setProperty("org.quartz.scheduler.makeSchedulerThreadDaemon", "true");
            properties.setProperty("org.quartz.scheduler.skipUpdateCheck", "true");
            properties.setProperty("org.quartz.threadPool.class", "org.quartz.simpl.SimpleThreadPool");
            properties.setProperty("org.quartz.threadPool.threadCount", "1");
            properties.setProperty("org.quartz.threadPool.threadPriority", "4");
            properties.setProperty("org.quartz.threadPool.makeThreadsDaemons", "true");
        } else {
            String resource = "/quartz-config/quartz.properties";
            try (InputStream stream = LegacySchedulerRuntimeServices.class.getResourceAsStream(resource)) {
                if (stream == null) {
                    throw new IOException("Missing Quartz configuration resource: " + resource);
                }
                String content = new PropertyPlaceholderHelper("${", "}", ":=", null, false)
                        .replacePlaceholders(new String(stream.readAllBytes(), StandardCharsets.UTF_8),
                                environment::getProperty);
                properties.load(new StringReader(content));
            }
        }
        properties.putAll(Binder.get(environment)
                .bind("spring.quartz.properties", Bindable.mapOf(String.class, String.class)).orElse(Map.of()));
        String name = environment.getProperty("spring.quartz.scheduler-name");
        if (name != null) {
            properties.setProperty("org.quartz.scheduler.instanceName", name);
        }
        String uri = properties.getProperty("org.quartz.jobStore.mongoUri");
        if (uri != null && !uri.startsWith("mongodb://") && !uri.startsWith("mongodb+srv://")) {
            properties.setProperty("org.quartz.jobStore.mongoUri", "mongodb://" + uri);
        }
        return properties;
    }
}
