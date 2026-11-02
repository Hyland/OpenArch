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
package com.hyland.openarch.ecm.core.storage.mongodb.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.storage.dbs.DBSPubSubInvalidator;
import com.hyland.openarch.ecm.core.storage.mongodb.MongoDBRepositoryDescriptor;

/** Native equivalent of the default MongoDB XML contributions, using the existing property names and defaults. */
@ConfigurationProperties("nuxeo.dbs")
public record MongoDBRepositoriesProperties(@DefaultValue("0") int minPoolSize, @DefaultValue("20") int maxPoolSize,
        @DefaultValue("100") int blockingTimeoutMillis, @DefaultValue Fulltext fulltext, @DefaultValue Cache cache) {

    public record Fulltext(@DefaultValue("false") boolean disabled, @DefaultValue("false") boolean storedInBlob,
            Integer fieldSizeLimit) {
    }

    public record Cache(@DefaultValue("1000") long maxSize, @DefaultValue("10") int concurrencyLevel,
            @DefaultValue("10") long ttl) {
    }

    public MongoDBRepositoryDescriptor descriptor(String name, int defaultFulltextLimit) {
        var descriptor = new MongoDBRepositoryDescriptor();
        descriptor.name = name;
        descriptor.label = "label." + name + ".repository";
        descriptor.pool = new PoolConfiguration();
        descriptor.pool.setMinPoolSize(minPoolSize);
        descriptor.pool.setMaxPoolSize(maxPoolSize);
        descriptor.pool.setBlockingTimeoutMillis(blockingTimeoutMillis);
        descriptor.isFulltextDisabled = fulltext.disabled();
        descriptor.fulltextStoredInBlob = fulltext.storedInBlob();
        descriptor.setFulltextFieldSizeLimit(fulltext.fieldSizeLimit() == null ? defaultFulltextLimit
                : fulltext.fieldSizeLimit());
        descriptor.setCacheEnabled(true);
        descriptor.cacheMaxSize = cache.maxSize();
        descriptor.cacheConcurrencyLevel = cache.concurrencyLevel();
        descriptor.cacheTTL = cache.ttl();
        descriptor.clusterInvalidatorClass = DBSPubSubInvalidator.class;
        return descriptor;
    }
}
