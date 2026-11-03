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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.model.EmbeddingModel;
import com.hyland.openarch.opensearch.config.EmbeddingsParserDescriptor;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;
import com.hyland.openarch.opensearch.io.ParquetEmbeddingsParser;

class EmbeddingsParserLoaderTest {

    @Test
    void loadShouldReturnDefaultParserWhenContributionsAreNull() {
        EmbeddingsParser parser = EmbeddingsParserLoader.load(null);

        assertThat(parser).isInstanceOf(ParquetEmbeddingsParser.class);
    }

    @Test
    void loadShouldReturnDefaultParserWhenNoContributionIsRegistered() {
        EmbeddingsParser parser = EmbeddingsParserLoader.load(Map.of());

        assertThat(parser).isInstanceOf(ParquetEmbeddingsParser.class);
    }

    @Test
    void loadShouldReturnContributedParserWhenSingleContributionIsRegistered() {
        ContributedEmbeddingsParser expected = new ContributedEmbeddingsParser();
        Map<String, EmbeddingsParserDescriptor> descriptors = Map.of(
                "test", descriptor(ContributedEmbeddingsParser.class, expected));

        EmbeddingsParser parserFromService = EmbeddingsParserLoader.load(descriptors);

        assertThat(parserFromService).isSameAs(expected);
    }

    @Test
    void loadShouldThrowWhenMultipleContributionsAreRegistered() {
        Map<String, EmbeddingsParserDescriptor> descriptors = Map.of(
                "first", descriptor(ContributedEmbeddingsParser.class, new ContributedEmbeddingsParser()),
                "second", descriptor(AnotherContributedEmbeddingsParser.class, new AnotherContributedEmbeddingsParser()));

        assertThatThrownBy(() -> EmbeddingsParserLoader.load(descriptors)).isInstanceOf(RepositoryException.class)
                                                                         .hasMessageContaining("Multiple EmbeddingsParser contributions found")
                                                                         .hasMessageContaining(ContributedEmbeddingsParser.class.getName())
                                                                         .hasMessageContaining(AnotherContributedEmbeddingsParser.class.getName())
                                                                         .hasMessageContaining("Exactly one parser is supported at this stage");
    }

    private static EmbeddingsParserDescriptor descriptor(Class<? extends EmbeddingsParser> parserClass,
            EmbeddingsParser parserInstance) {
        EmbeddingsParserDescriptor descriptor = Mockito.mock(EmbeddingsParserDescriptor.class);
        Mockito.doReturn(parserClass).when(descriptor).getParserClass();
        when(descriptor.newInstance()).thenReturn(parserInstance);
        return descriptor;
    }

    public static class ContributedEmbeddingsParser implements EmbeddingsParser {

        @Override
        public Collection<EmbeddingModel> parse(Blob blob, String repositoryName, String parentDocId,
                String embeddingsType) {
            return List.of();
        }
    }

    public static class AnotherContributedEmbeddingsParser implements EmbeddingsParser {

        @Override
        public Collection<EmbeddingModel> parse(Blob blob, String repositoryName, String parentDocId,
                String embeddingsType) {
            return List.of();
        }
    }
}
