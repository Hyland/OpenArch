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

import jakarta.annotation.PreDestroy;

import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;

class QueryTestIndexCleanup {

    private final OpenSearchService search;

    private final OpenSearchIndexConfig index;

    QueryTestIndexCleanup(OpenSearchService search, OpenSearchIndexConfig index) {
        this.search = search;
        this.index = index;
    }

    @PreDestroy
    void deleteIndex() {
        if (search.getClient().indexExists(index.getName())) {
            search.getClient().deleteIndex(index.getName(), 30);
        }
    }
}
