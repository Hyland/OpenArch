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
package com.hyland.openarch.rest.query.test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.Environment;
import org.springframework.util.PropertyPlaceholderHelper;

import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.platform.test.UserManagerMockTestConfiguration;
import com.hyland.openarch.opensearch.NativeOpenSearchAutoConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import com.hyland.openarch.rest.auth.RolesAllowedInterceptor;
import com.hyland.openarch.rest.document.ObjectMapperConfiguration;
import com.hyland.openarch.rest.exception.RepositoryExceptionController;
import com.hyland.openarch.rest.query.QueryAPI;
import com.hyland.openarch.runtime.springboot.auth.RepositoryLoginFilter;
import com.hyland.openarch.runtime.springboot.transaction.TransactionFilter;

@TestConfiguration(proxyBeanMethods = false)
@EnableAspectJAutoProxy(proxyTargetClass = true)
@Import({ QueryAPI.class, QueryAPITestConfiguration.class, UserManagerMockTestConfiguration.class,
        ObjectMapperConfiguration.class, RepositoryExceptionController.class, RolesAllowedInterceptor.class,
        RepositoryLoginFilter.class, TransactionFilter.class })
@ImportAutoConfiguration({ NativeOpenSearchAutoConfiguration.class, NativeSearchIndexingAutoConfiguration.class,
        JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class, WebMvcAutoConfiguration.class })
public class NativeQueryAPITestConfiguration {

    @Bean
    OpenSearchIndexConfig queryTestIndex() throws IOException {
        return new OpenSearchIndexConfig("native-query-api-" + UUID.randomUUID(), "test", "doc", false, 1,
                resource("default-doc-settings.json"), resource("default-doc-dynamic-settings.json"),
                resource("default-doc-mapping.json"), new String[] { "*" }, new String[] { "sys_fulltextBinary" });
    }

    @Bean(destroyMethod = "close")
    AutoCloseable queryTestIndexCleanup(OpenSearchService search,
            @Qualifier("queryTestIndex") OpenSearchIndexConfig queryTestIndex) {
        return () -> {
            if (search.getClient().indexExists(queryTestIndex.getName())) {
                search.getClient().deleteIndex(queryTestIndex.getName(), 30);
            }
        };
    }

    @Bean
    ContentModelResource queryTestSchemas() {
        return model("opensearch-test-contrib-schemas.json", false, 100);
    }

    @Bean
    ContentModelResource queryTestTypes() {
        return model("opensearch-test-contrib-types.json", false, 200);
    }

    @Bean
    ContentModelResource queryTestTypesPatch() {
        return model("opensearch-test-contrib-types.patch.json", true, 300);
    }

    private static String resource(String name) throws IOException {
        return new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8);
    }

    private static ContentModelResource model(String name, boolean patch, int order) {
        return new ContentModelResource("query-api:" + name,
                NativeQueryAPITestConfiguration.class.getResource("/model/" + name), patch, order);
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class EmbeddingsConfiguration {

        @Bean
        OpenSearchIndexConfig queryTestEmbeddingsIndex(Environment environment) throws IOException {
            return new OpenSearchIndexConfig("native-query-embeddings-" + UUID.randomUUID(), "test", "embeddings",
                    false, 1, resource("opensearch-embeddings-settings.json", environment),
                    resource("opensearch-embeddings-dynamic-settings.json", environment),
                    resource("opensearch-embeddings-mapping.json", environment),
                    new String[] { "*" }, new String[] { "sys_fulltextBinary" });
        }

        @Bean(destroyMethod = "close")
        AutoCloseable queryTestEmbeddingsIndexCleanup(OpenSearchService search,
                @Qualifier("queryTestEmbeddingsIndex") OpenSearchIndexConfig index) {
            return () -> {
                if (search.getClient().indexExists(index.getName())) {
                    search.getClient().deleteIndex(index.getName(), 30);
                }
            };
        }

        private static String resource(String name, Environment environment) throws IOException {
            return new PropertyPlaceholderHelper("${", "}", ":=", null, false)
                    .replacePlaceholders(NativeQueryAPITestConfiguration.resource(name), environment::getProperty);
        }
    }
}
