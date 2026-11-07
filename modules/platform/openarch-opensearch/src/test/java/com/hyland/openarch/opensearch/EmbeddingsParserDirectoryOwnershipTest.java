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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;

import io.dropwizard.metrics5.MetricRegistry;

class EmbeddingsParserDirectoryOwnershipTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void receivingDeploymentDirectoryMaterializesRealParquetAndCleansItAfterParsing(String mode) throws Exception {
        var temporary = directory.resolve("receiving");
        var blob = spy(Blobs.createBlob(new ClassPathResource("test-embeddings.parquet").getContentAsByteArray()));
        runner(mode).withPropertyValues("nuxeo.tmp.dir=" + temporary).run(context -> {
            assertThat(context).hasNotFailed();
            var parser = context.getBean(EmbeddingsParser.class);
            assertThat(parser.parse(blob, "repository", "parent", "type")).hasSize(3);
            verify(blob).getCloseableFile(null, temporary);
            try (var files = Files.list(temporary)) {
                assertThat(files).isEmpty();
            }
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void suppliedParserSuppressesUnusedDirectoryCreation(String mode) throws Exception {
        var unavailable = Files.writeString(directory.resolve("not-a-directory"), "content");
        EmbeddingsParser parser = (blob, repository, parent, type) -> List.of();
        runner(mode).withPropertyValues("nuxeo.tmp.dir=" + unavailable.resolve("child"))
                .withBean(EmbeddingsParser.class, () -> parser).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(EmbeddingsParser.class);
                    assertThat(context.getBean(EmbeddingsParser.class)).isSameAs(parser);
                });
    }

    private ApplicationContextRunner runner(String mode) {
        var client = mock(OpenSearchClient.class);
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(NativeOpenSearchAutoConfiguration.class,
                        LegacyOpenSearchAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean(MetricRegistry.class, MetricRegistry::new)
                .withBean(CoreSessionAccess.class, () -> mock(CoreSessionAccess.class))
                .withBean(RepositoryService.class, () -> mock(RepositoryService.class))
                .withBean("openSearchClientFactory", Supplier.class, () -> (Supplier<OpenSearchClient>) () -> client);
    }
}
