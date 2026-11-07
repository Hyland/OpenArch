/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.opensearch.config;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_FULLTEXT_BINARY;
import static com.hyland.openarch.opensearch.OpenSearchConstants.ALL_FIELDS;
import static com.hyland.openarch.opensearch.OpenSearchConstants.DOC_TYPE;
import static com.hyland.openarch.opensearch.OpenSearchConstants.EMBEDDINGS_TYPE;

import org.apache.commons.lang3.StringUtils;
import com.hyland.openarch.opensearch.core.IncrementalIndexNameGenerator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Typed configuration for an index; resource resolution belongs to the owning Spring configuration.
 *
 * @author <a href="mailto:tdelprat@nuxeo.com">Tiry</a>
 */
public class OpenSearchIndexConfig {

    public static final String DEFAULT_SETTING_FILE = "default-doc-settings.json";

    public static final String DEFAULT_DYNAMIC_SETTING_FILE = "default-doc-dynamic-settings.json";

    public static final String DEFAULT_MAPPING_FILE = "default-doc-mapping.json";

    protected static final String NUMBER_OF_SHARDS = "number_of_shards";

    protected static final ObjectMapper MAPPER = new ObjectMapper();

    protected static final String DEFAULT_REPOSITORY_NAME = "default";

    protected static final String WRITE_SUFFIX = "-write";

    protected boolean isEnabled = true;

    protected String name;

    // @since 9.3
    protected boolean manageAlias;

    // @since 9.3
    protected String writeAlias;

    protected String repositoryName;

    protected String type = DOC_TYPE;

    protected boolean create = true;

    /**
     * Number of primary shards for this index, overriding {@code number_of_shards} from the settings file.
     * <p>
     * Lets each index use a shard count matching its data volume while sharing a single settings file. When unset, the
     * value from the settings file applies.
     */
    protected Integer numberOfShards;

    protected String settings;

    protected String dynamicSettings;

    protected String mapping;

    protected String[] excludes;

    protected String[] includes;

    public OpenSearchIndexConfig(String name, String repositoryName, String type, boolean manageAlias,
            Integer numberOfShards, String settings, String dynamicSettings, String mapping,
            String[] includes, String[] excludes) {
        this(name, repositoryName, type, manageAlias, null, numberOfShards, settings, dynamicSettings, mapping, includes,
                excludes);
    }

    public OpenSearchIndexConfig(String name, String repositoryName, String type, boolean manageAlias,
            String writeAlias, Integer numberOfShards, String settings, String dynamicSettings, String mapping,
            String[] includes, String[] excludes) {
        this.name = java.util.Objects.requireNonNull(name);
        this.repositoryName = java.util.Objects.requireNonNull(repositoryName);
        this.type = java.util.Objects.requireNonNull(type);
        this.manageAlias = manageAlias;
        this.writeAlias = writeAlias;
        this.numberOfShards = numberOfShards;
        this.settings = java.util.Objects.requireNonNull(settings);
        this.dynamicSettings = java.util.Objects.requireNonNull(dynamicSettings);
        this.mapping = java.util.Objects.requireNonNull(mapping);
        this.includes = includes.clone();
        this.excludes = excludes.clone();
    }

    @Override
    public String toString() {
        if (isEnabled()) {
            return String.format("OpenSearchIndexConfig(%s, %s, %s)", getName(), getRepositoryName(), getType());
        }
        return "OpenSearchIndexConfig disabled";
    }

    public String[] getExcludes() {
        if (excludes == null) {
            return new String[] { SYS_FULLTEXT_BINARY };
        }
        return excludes;
    }

    public String[] getIncludes() {
        if (includes == null || includes.length == 0) {
            return new String[] { ALL_FIELDS };
        }
        return includes;
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public String getSettings() {
        return overrideNumberOfShards(settings);
    }

    public Integer getNumberOfShards() {
        return numberOfShards;
    }

    /**
     * Applies the {@code numberOfShards} descriptor attribute on top of the resolved settings, so that indexes sharing
     * a settings file can still use different shard counts.
     *
     * @return the settings with {@code number_of_shards} overridden, unchanged when no attribute is configured
     */
    protected String overrideNumberOfShards(String settingsJson) {
        if (numberOfShards == null) {
            return settingsJson;
        }
        if (numberOfShards < 1) {
            throw new IllegalArgumentException("Invalid " + NUMBER_OF_SHARDS + " for index: " + name + ", must be at"
                    + " least 1 but is: " + numberOfShards);
        }
        try {
            JsonNode tree = MAPPER.readTree(settingsJson);
            if (!(tree instanceof ObjectNode node)) {
                throw new IllegalArgumentException(
                        "Cannot override " + NUMBER_OF_SHARDS + " for index: " + name
                                + ", settings is not a JSON object: " + settingsJson);
            }
            node.put(NUMBER_OF_SHARDS, numberOfShards);
            return MAPPER.writeValueAsString(node);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Cannot override " + NUMBER_OF_SHARDS + " for index: " + name, e);
        }
    }

    public String getDynamicSettings() {
        return dynamicSettings;
    }

    public String getMapping() {
        return mapping;
    }

    public boolean mustCreate() {
        return create;
    }

    public void setCreate(boolean create) {
        this.create = create;
    }

    public String getRepositoryName() {
        // Document and embeddings indices default to "default" repository if not specified
        if ((isDocumentIndex() || isEmbeddingsIndex()) && StringUtils.isBlank(repositoryName)) {
            repositoryName = DEFAULT_REPOSITORY_NAME;
        }
        return repositoryName;
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public void setEnabled(boolean isEnabled) {
        this.isEnabled = isEnabled;
    }

    /**
     * Return true if the index/mapping is associated with a OpenArch document repository
     *
     * @since 7.4
     */
    public boolean isDocumentIndex() {
        return DOC_TYPE.equals(getType());
    }

    /**
     * Return true if the index is an embeddings index
     */
    public boolean isEmbeddingsIndex() {
        return EMBEDDINGS_TYPE.equals(getType());
    }

    // @since 9.3
    public boolean hasExplicitWriteIndex() {
        return StringUtils.isNotBlank(writeAlias);
    }

    // @since 9.3
    public String writeIndexOrAlias() {
        // Custom alias managed outside of OpenArch
        if (hasExplicitWriteIndex()) {
            return writeAlias;
        }
        // OpenArch manages the write alias
        if (manageAlias) {
            return name + WRITE_SUFFIX;
        }
        // Simple index
        return name;
    }

    // @since 9.3
    public boolean manageAlias() {
        return manageAlias;
    }

    // @since 9.3
    public String newWriteIndexForAlias(String aliasName, String oldIndexName) {
        // TODO make the alias resolver configurable
        return new IncrementalIndexNameGenerator().getNextIndexName(aliasName, oldIndexName);
    }
}
