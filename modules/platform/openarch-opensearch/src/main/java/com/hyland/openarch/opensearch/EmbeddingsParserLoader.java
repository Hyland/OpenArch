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

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.opensearch.io.EmbeddingsParser;

/**
 * Utility for loading the embeddings parser with validation that exactly one parser is registered.
 * Throws RepositoryException if multiple parsers are found; falls back to the default if none are registered.
 */
public class EmbeddingsParserLoader {
    private static final Logger log = LogManager.getLogger(EmbeddingsParserLoader.class);

    private EmbeddingsParserLoader() {
        // utility class
    }

    /** Selects a supplied parser without reflective construction or primary-bean ambiguity suppression. */
    public static EmbeddingsParser load(List<EmbeddingsParser> parsers) {
        Objects.requireNonNull(parsers);
        if (parsers.isEmpty()) {
            log.debug("No EmbeddingsParser contributions registered; using default parser");
            return EmbeddingsParser.newParser();
        }

        if (parsers.size() > 1) {
            String classes = parsers.stream().map(parser -> parser.getClass().getName()).collect(Collectors.joining(", "));
            throw new RepositoryException("Multiple EmbeddingsParser contributions found (" + classes + "). Exactly one parser is supported at this stage.");
        }

        EmbeddingsParser parser = parsers.getFirst();
        log.info("Using EmbeddingsParser implementation: {}", parser.getClass().getName());
        return parser;
    }
}
