/*
 * (C) Copyright 2016-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.opensearch.test.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.schema.types.Type;
import com.hyland.openarch.opensearch.api.OpenSearchIterableQueryResultImpl;
import com.hyland.openarch.opensearch.api.OpenSearchScrollResult;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.io.DocumentDTO;
import com.hyland.openarch.opensearch.query.OpenSearchQueryBuilder;
import org.opensearch.client.opensearch.core.SearchResponse;
import org.opensearch.client.opensearch.core.search.Hit;
import org.opensearch.client.opensearch.core.search.TotalHitsRelation;

class TestOpenSearchIterableQueryResultImpl {

    private static final int PAGE_SIZE = 20;

    private static final int TOTAL_HITS = 100;

    @Test
    void iteratesAllResultsAcrossScrollPagesAndClosesScroll() {
        OpenSearchService service = mock(OpenSearchService.class);
        OpenSearchQueryBuilder query = queryWithSelectedFields();
        OpenSearchScrollResult firstPage = page(query, 0);
        when(service.scroll(any())).thenReturn(page(query, 20), page(query, 40), page(query, 60), page(query, 80));

        OpenSearchIterableQueryResultImpl iterable = new OpenSearchIterableQueryResultImpl(service, firstPage);
        assertEquals(TOTAL_HITS, iterable.size());
        assertEquals(0, iterable.pos());
        assertTrue(iterable.mustBeClosed());
        assertTrue(iterable.hasNext());

        List<Map<String, Object>> rows = new ArrayList<>(TOTAL_HITS);
        iterable.forEachRemaining(rows::add);

        assertEquals(TOTAL_HITS, rows.size());
        assertEquals("folder0", rows.getFirst().get("sys_id"));
        assertEquals("/folder99", rows.getLast().get("sys_path"));
        verify(service, times(4)).scroll(any());

        iterable.close();
        iterable.close();
        verify(service, times(1)).clearScroll(any());
        assertEquals(-1, iterable.pos());
        assertThrows(IllegalStateException.class, iterable::hasNext);
    }

    @Test
    void skipToAdvancesAcrossPagesAndRemainingRowsCanBeRead() {
        OpenSearchService service = mock(OpenSearchService.class);
        OpenSearchQueryBuilder query = queryWithSelectedFields();
        when(service.scroll(any())).thenReturn(page(query, 20), page(query, 40), page(query, 60), page(query, 80));

        OpenSearchIterableQueryResultImpl iterable = new OpenSearchIterableQueryResultImpl(service, page(query, 0));
        iterable.skipTo(70);
        verify(service, times(3)).scroll(any());

        List<Map<String, Object>> remaining = new ArrayList<>();
        iterable.forEachRemaining(remaining::add);

        assertEquals(30, remaining.size());
        assertEquals("folder70", remaining.getFirst().get("sys_id"));
        assertEquals("folder99", remaining.getLast().get("sys_id"));
        verify(service, times(4)).scroll(any());
        iterable.close();
        verify(service, times(1)).clearScroll(any());
    }

    @Test
    void rejectsScrollResultWithoutSelectedFields() {
        OpenSearchQueryBuilder query = mock(OpenSearchQueryBuilder.class);
        when(query.getSelectFieldsAndTypes()).thenReturn(Map.of());
        OpenSearchScrollResult result = new OpenSearchScrollResult(response(0, 0), query, "scroll-id", 10_000);

        assertThrows(IllegalArgumentException.class,
                () -> new OpenSearchIterableQueryResultImpl(mock(OpenSearchService.class), result));
    }

    private static OpenSearchQueryBuilder queryWithSelectedFields() {
        OpenSearchQueryBuilder query = mock(OpenSearchQueryBuilder.class);
        Map<String, Type> fields = new HashMap<>();
        fields.put("sys_id", mock(Type.class));
        fields.put("sys_path", mock(Type.class));
        when(query.getSelectFieldsAndTypes()).thenReturn(fields);
        return query;
    }

    private static OpenSearchScrollResult page(OpenSearchQueryBuilder query, int start) {
        return new OpenSearchScrollResult(response(start, Math.min(start + PAGE_SIZE, TOTAL_HITS)), query, "scroll-id",
                10_000);
    }

    private static SearchResponse<DocumentDTO> response(int start, int end) {
        List<Hit<DocumentDTO>> hits = new ArrayList<>(end - start);
        for (int i = start; i < end; i++) {
            String id = "folder" + i;
            hits.add(Hit.of(hit -> hit.id(id).score(1.0).source(new DocumentDTO(Map.of("sys_id", id,
                    "sys_path", "/" + id)))));
        }
        return SearchResponse.searchResponseOf(search -> search.took(1).timedOut(false)
                .shards(shards -> shards.total(1).successful(1).failed(0))
                .hits(result -> result.total(total -> total.value(TOTAL_HITS).relation(TotalHitsRelation.Eq))
                        .hits(hits)));
    }
}
