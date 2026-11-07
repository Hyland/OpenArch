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

import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.model.EmbeddingModel;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;
import com.hyland.openarch.opensearch.io.ParquetEmbeddingsParser;

class EmbeddingsParserLoaderTest {

    @Test
    void loadRejectsMissingOwnerCollection() {
        assertThatThrownBy(() -> EmbeddingsParserLoader.load(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void loadShouldReturnDefaultParserWhenNoContributionIsRegistered() {
        EmbeddingsParser parser = EmbeddingsParserLoader.load(List.of());

        assertThat(parser).isInstanceOf(ParquetEmbeddingsParser.class);
    }

    @Test
    void loadShouldReturnContributedParserWhenSingleContributionIsRegistered() {
        ContributedEmbeddingsParser expected = new ContributedEmbeddingsParser();
        EmbeddingsParser parserFromService = EmbeddingsParserLoader.load(List.of(expected));

        assertThat(parserFromService).isSameAs(expected);
    }

    @Test
    void loadShouldThrowWhenMultipleContributionsAreRegistered() {
        List<EmbeddingsParser> parsers = List.of(new ContributedEmbeddingsParser(),
                new AnotherContributedEmbeddingsParser());

        assertThatThrownBy(() -> EmbeddingsParserLoader.load(parsers)).isInstanceOf(RepositoryException.class)
                                                                         .hasMessageContaining("Multiple EmbeddingsParser contributions found")
                                                                         .hasMessageContaining(ContributedEmbeddingsParser.class.getName())
                                                                         .hasMessageContaining(AnotherContributedEmbeddingsParser.class.getName())
                                                                         .hasMessageContaining("Exactly one parser is supported at this stage");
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
