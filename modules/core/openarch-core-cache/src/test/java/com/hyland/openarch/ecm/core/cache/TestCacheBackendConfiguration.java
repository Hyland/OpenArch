/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.cache.config.CacheServiceAutoConfiguration;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;
import com.hyland.openarch.runtime.metrics.config.MetricsRegistryAutoConfiguration;
import com.hyland.openarch.runtime.pubsub.config.PubSubAutoConfiguration;

public class TestCacheBackendConfiguration {

    protected static final String NAME = "myid";

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(ClusterNodeAutoConfiguration.class, MetricsRegistryAutoConfiguration.class,
                    PubSubAutoConfiguration.class, CacheServiceAutoConfiguration.class));

    @Test
    public void testConfig() {
        runner.withBean(CacheConfiguration.class,
                () -> new CacheConfiguration(NAME, 123, Map.of("foo", "foovalue", "bar", "barvalue"))).run(context -> {
                    CacheServiceImpl service = context.getBean(CacheServiceImpl.class);
                    CacheBackendConfiguration desc = service.getCacheBackendConfiguration(NAME);
                    assertNotNull(desc);
                    assertEquals(NAME, desc.getName());
                    assertEquals(123, desc.getTTL());
                    assertEquals(Map.of("foo", "foovalue", "bar", "barvalue"), desc.getOptions());
                    assertNotNull(service.getCache(NAME));
                });
    }

    @Test
    public void testContextSpecificReplacement() {
        runner.withBean(CacheConfiguration.class,
                () -> new CacheConfiguration(NAME, 123, Map.of("foo", "foovalue", "bar", "barvalue"))).run(first -> {
                    runner.withBean(CacheConfiguration.class,
                            () -> new CacheConfiguration(NAME, 456, Map.of("foo", "foovalue2", "bar", "barvalue")))
                          .run(second -> {
                              CacheServiceImpl service = second.getBean(CacheServiceImpl.class);
                              CacheBackendConfiguration desc = service.getCacheBackendConfiguration(NAME);
                              assertEquals(456, desc.getTTL());
                              assertEquals(Map.of("foo", "foovalue2", "bar", "barvalue"), desc.getOptions());
                              assertNotNull(service.getCache(NAME));
                          });
                    assertEquals(123, first.getBean(CacheServiceImpl.class).getCacheBackendConfiguration(NAME).getTTL());
                });
    }

    @Test
    public void testOmittedDefinition() {
        runner.run(context -> {
            CacheServiceImpl service = context.getBean(CacheServiceImpl.class);
            assertNull(service.getCacheBackendConfiguration(NAME));
            assertNull(service.getCache(NAME));
        });
    }

    @Test
    public void testIndependentDefinitionDoesNotInheritOtherContextsOptions() {
        runner.withBean(CacheConfiguration.class, () -> new CacheConfiguration(NAME, 456, Map.of("foo", "foovalue2")))
              .run(context -> {
                  CacheServiceImpl service = context.getBean(CacheServiceImpl.class);
                  CacheBackendConfiguration desc = service.getCacheBackendConfiguration(NAME);
                  assertEquals(456, desc.getTTL());
                  assertEquals(Map.of("foo", "foovalue2"), desc.getOptions());
                  assertNotNull(service.getCache(NAME));
              });
    }

    @Test
    public void testRegisterCache() {
        runner.run(context -> {
            CacheServiceImpl service = context.getBean(CacheServiceImpl.class);
            assertNull(service.getCacheBackendConfiguration(NAME));
            assertNull(service.getCache(NAME));
            service.registerCache(NAME);
            CacheBackendConfiguration desc = service.getCacheBackendConfiguration(NAME);
            assertNotNull(desc);
            assertEquals(service.getCacheBackendConfiguration(CacheServiceImpl.DEFAULT_CACHE_ID).getTTL(), desc.getTTL());
            assertEquals(service.getCacheBackendConfiguration(CacheServiceImpl.DEFAULT_CACHE_ID).getOptions(), desc.getOptions());
            assertNotNull(service.getCache(NAME));
        });
    }

}
