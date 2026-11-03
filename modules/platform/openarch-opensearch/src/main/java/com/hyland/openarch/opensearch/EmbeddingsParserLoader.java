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

import java.util.Map;
import java.util.stream.Collectors;

import com.hyland.openarch.ecm.core.api.RepositoryException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.opensearch.config.EmbeddingsParserDescriptor;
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

    /** Loads the parser from the contributed parser descriptors. */
    public static EmbeddingsParser load(Map<String, EmbeddingsParserDescriptor> descriptors) {
        if (descriptors == null || descriptors.isEmpty()) {
            log.debug("No EmbeddingsParser contributions registered; using default parser");
            return EmbeddingsParser.newParser();
        }

        if (descriptors.size() > 1) {
            // should never occur: tests should ensure only one contribution is active
            String classes = descriptors.values().stream().map(d -> d.getParserClass().getName()).collect(Collectors.joining(", "));
            throw new RepositoryException("Multiple EmbeddingsParser contributions found (" + classes + "). Exactly one parser is supported at this stage.");
        }

        if (descriptors.size() == 1) {
            // should only occur from test contributions
            EmbeddingsParserDescriptor desc = descriptors.values().iterator().next();
            EmbeddingsParser parser = newParser(desc);
            log.info("Using EmbeddingsParser implementation: {}", parser.getClass().getName());

            return parser;
        }

        return EmbeddingsParser.newParser();
    }

    private static EmbeddingsParser newParser(EmbeddingsParserDescriptor desc) {
        try {
            EmbeddingsParser parser = desc.newInstance();
            log.debug("Registered EmbeddingsParser: {}", desc.getParserClass().getName());
            return parser;
        } catch (RuntimeException e) {
            throw new RepositoryException("Failed to instantiate EmbeddingsParser: " + desc.getParserClass().getName(), e);
        }
    }
}
