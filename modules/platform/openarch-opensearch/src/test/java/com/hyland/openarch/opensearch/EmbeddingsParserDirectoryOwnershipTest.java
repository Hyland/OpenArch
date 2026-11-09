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
package com.hyland.openarch.opensearch;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.function.Supplier;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;

import io.dropwizard.metrics5.MetricRegistry;

class EmbeddingsParserDirectoryOwnershipTest {

    @Test
    void defaultParserMaterializesRealParquet() throws Exception {
        var blob = spy(Blobs.createBlob(new ClassPathResource("test-embeddings.parquet").getContentAsByteArray()));
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            var parser = context.getBean(EmbeddingsParser.class);
            assertThat(parser.parse(blob, "repository", "parent", "type")).hasSize(3);
            verify(blob).getCloseableFile(null);
        });
    }

    @Test
    void suppliedParserOverridesDefault() {
        EmbeddingsParser parser = (blob, repository, parent, type) -> List.of();
        runner().withBean(EmbeddingsParser.class, () -> parser).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(EmbeddingsParser.class);
                    assertThat(context.getBean(EmbeddingsParser.class)).isSameAs(parser);
                });
    }

    private ApplicationContextRunner runner() {
        var client = mock(OpenSearchClient.class);
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(OpenSearchServiceAutoConfiguration.class))

                .withBean(MetricRegistry.class, MetricRegistry::new)
                .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                .withBean(RepositoryService.class, () -> mock(RepositoryService.class))
                .withBean("openSearchClientFactory", Supplier.class, () -> (Supplier<OpenSearchClient>) () -> client);
    }
}
