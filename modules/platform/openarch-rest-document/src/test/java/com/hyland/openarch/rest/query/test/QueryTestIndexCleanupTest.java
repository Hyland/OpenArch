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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;

class QueryTestIndexCleanupTest {

    @Test
    void deletesEachOwnedIndexOnlyWhenTheContextCloses() {
        var search = mock(OpenSearchService.class, RETURNS_DEEP_STUBS);
        var first = index("query-api");
        var second = index("query-embeddings");
        var client = search.getClient();
        when(client.indexExists(first.getName())).thenReturn(true);
        when(client.indexExists(second.getName())).thenReturn(true);
        new ApplicationContextRunner()
                .withBean("first", QueryTestIndexCleanup.class, () -> new QueryTestIndexCleanup(search, first))
                .withBean("second", QueryTestIndexCleanup.class, () -> new QueryTestIndexCleanup(search, second))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("first")).isNotInstanceOf(AutoCloseable.class);
                    verify(client, never()).deleteIndex(first.getName(), 30);
                    verify(client, never()).deleteIndex(second.getName(), 30);
                });
        verify(client).deleteIndex(first.getName(), 30);
        verify(client).deleteIndex(second.getName(), 30);
    }

    @Test
    void leavesMissingIndicesAlone() {
        var search = mock(OpenSearchService.class, RETURNS_DEEP_STUBS);
        var index = index("missing");
        new ApplicationContextRunner()
                .withBean(QueryTestIndexCleanup.class, () -> new QueryTestIndexCleanup(search, index))
                .run(context -> assertThat(context).hasNotFailed());
        verify(search.getClient()).indexExists(index.getName());
        verify(search.getClient(), never()).deleteIndex(index.getName(), 30);
    }

    private static OpenSearchIndexConfig index(String name) {
        var index = mock(OpenSearchIndexConfig.class);
        when(index.getName()).thenReturn(name);
        return index;
    }
}
