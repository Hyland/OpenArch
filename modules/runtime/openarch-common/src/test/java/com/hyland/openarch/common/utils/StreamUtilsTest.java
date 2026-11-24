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
package com.hyland.openarch.common.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

class StreamUtilsTest {

    private static List<String> difference(List<String> items, List<String> excluded) {
        try (Stream<String> result = StreamUtils.sortedDifference(items.stream(), excluded.stream(),
                Comparator.naturalOrder())) {
            return result.toList();
        }
    }

    @Test
    void testSortedDifference() {
        assertThat(difference(List.of("a", "b", "c", "d"), List.of("a", "c"))).containsExactly("b", "d");
        assertThat(difference(List.of("a", "b"), List.of())).containsExactly("a", "b");
        assertThat(difference(List.of(), List.of("a"))).isEmpty();
        // excluded elements before, between, after and not among the items
        assertThat(difference(List.of("b", "c", "d", "e"), List.of("a", "b", "d", "f", "g"))).containsExactly("c", "e");
        assertThat(difference(List.of("a", "b"), List.of("a", "b"))).isEmpty();
    }

    @Test
    void testSortedDifferenceUsesTheComparator() {
        Stream<String> items = Stream.of("c", "b", "a");
        Stream<String> excluded = Stream.of("B");
        try (Stream<String> result = StreamUtils.sortedDifference(items, excluded,
                String.CASE_INSENSITIVE_ORDER.reversed())) {
            assertThat(result.toList()).containsExactly("c", "a");
        }
    }

    @Test
    void testSortedDifferenceClosesBothInputs() {
        boolean[] closed = new boolean[2];
        Stream<String> items = Stream.of("a").onClose(() -> closed[0] = true);
        Stream<String> excluded = Stream.of("a").onClose(() -> closed[1] = true);
        StreamUtils.sortedDifference(items, excluded, Comparator.naturalOrder()).close();
        assertThat(closed).containsExactly(true, true);
    }

    @Test
    void testSortedDifferenceIteratorFailsPastTheEnd() {
        Iterator<String> it = StreamUtils.sortedDifference(List.of("a", "b").iterator(),
                List.of("a").iterator(), Comparator.naturalOrder());
        assertThat(it.next()).isEqualTo("b");
        assertThat(it.hasNext()).isFalse();
        assertThatThrownBy(it::next).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void testSortedDifferenceRejectsNullElements() {
        assertThatThrownBy(() -> StreamUtils.sortedDifference(Arrays.asList(null, "a").iterator(),
                List.of("a").iterator(), Comparator.nullsFirst(Comparator.<String> naturalOrder())).hasNext())
                        .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> StreamUtils.sortedDifference(List.of("a").iterator(),
                Arrays.asList((String) null).iterator(), Comparator.nullsFirst(Comparator.<String> naturalOrder())))
                        .isInstanceOf(NullPointerException.class);
    }

    private final Set<String> filteredOut = new HashSet<>();

    private final List<List<String>> batches = new ArrayList<>();

    private final Consumer<Set<String>> recorder = items -> batches.add(new ArrayList<>(items));

    private Iterator<String> batchIterator(int batchSize, Consumer<Set<String>> batchAction, String... items) {
        return StreamUtils.batchFilter(List.of(items).iterator(), item -> !filteredOut.contains(item),
                batchAction, batchSize);
    }

    private static List<String> drain(Iterator<String> it) {
        List<String> result = new ArrayList<>();
        it.forEachRemaining(result::add);
        return result;
    }

    @Test
    void testBatchFilterEmptySource() {
        Iterator<String> it = batchIterator(2, recorder);
        assertThat(it.hasNext()).isFalse();
        assertThat(batches).isEmpty();
        assertThatThrownBy(it::next).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void testBatchFilterKeepsSourceOrder() {
        assertThat(drain(batchIterator(10, recorder, "c", "a", "b"))).containsExactly("c", "a", "b");
    }

    @Test
    void testBatchFilterBatching() {
        assertThat(drain(batchIterator(2, recorder, "a", "b", "c", "d", "e"))).containsExactly("a", "b", "c", "d", "e");
        assertThat(batches).containsExactly(List.of("a", "b"), List.of("c", "d"), List.of("e"));
    }

    @Test
    void testBatchFilterExactMultipleOfBatchSizeHasNoEmptyTrailingBatch() {
        drain(batchIterator(2, recorder, "a", "b", "c", "d"));
        assertThat(batches).containsExactly(List.of("a", "b"), List.of("c", "d"));
    }

    @Test
    void testBatchFilterFilteredItemsAreSkippedAndDontCountInBatches() {
        filteredOut.addAll(List.of("b", "c"));
        assertThat(drain(batchIterator(2, recorder, "a", "b", "c", "d", "e"))).containsExactly("a", "d", "e");
        assertThat(batches).containsExactly(List.of("a", "d"), List.of("e"));
    }

    @Test
    void testBatchFilterBatchActionRemovesItems() {
        Consumer<Set<String>> action = items -> items.remove("b");
        assertThat(drain(batchIterator(2, action, "a", "b", "c", "d"))).containsExactly("a", "c", "d");
    }

    @Test
    void testBatchFilterBatchEntirelyRemovedContinuesWithNextBatch() {
        Consumer<Set<String>> action = items -> {
            if (items.contains("a")) {
                items.clear();
            }
        };
        Iterator<String> it = batchIterator(2, action, "a", "b", "c");
        assertThat(it.hasNext()).isTrue();
        assertThat(it.next()).isEqualTo("c");
        assertThat(it.hasNext()).isFalse();
    }

    @Test
    void testBatchFilterAllItemsFiltered() {
        filteredOut.addAll(List.of("a", "b"));
        assertThat(batchIterator(5, recorder, "a", "b").hasNext()).isFalse();
        assertThat(batches).containsExactly(List.of());
    }

    @Test
    void testBatchFilterBatchesAreFetchedLazily() {
        Iterator<String> it = batchIterator(2, recorder, "a", "b", "c");
        assertThat(batches).isEmpty();
        assertThat(it.next()).isEqualTo("a");
        assertThat(batches).hasSize(1);
        assertThat(it.next()).isEqualTo("b");
        assertThat(batches).hasSize(1);
        assertThat(it.next()).isEqualTo("c");
        assertThat(batches).hasSize(2);
    }

    @Test
    void testBatchFilterHasNextIsIdempotent() {
        Iterator<String> it = batchIterator(2, recorder, "a", "b");
        assertThat(it.hasNext()).isTrue();
        assertThat(it.hasNext()).isTrue();
        assertThat(batches).hasSize(1);
        assertThat(it.next()).isEqualTo("a");
    }

    @Test
    void testBatchFilterNextWithoutHasNext() {
        Iterator<String> it = batchIterator(1, recorder, "a", "b");
        assertThat(it.next()).isEqualTo("a");
        assertThat(it.next()).isEqualTo("b");
        assertThatThrownBy(it::next).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void testBatchFilterDuplicateItemsInABatchAreCollapsed() {
        assertThat(drain(batchIterator(10, recorder, "a", "a", "b"))).containsExactly("a", "b");
    }

    @Test
    void testBatchFilterInvalidBatchSize() {
        assertThatThrownBy(() -> batchIterator(0, recorder, "a")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> batchIterator(-1, recorder, "a")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void testBatchFilterStream() {
        boolean[] closed = new boolean[1];
        Stream<String> items = Stream.of("a", "b", "c").onClose(() -> closed[0] = true);
        try (Stream<String> result = StreamUtils.batchFilter(items, item -> !item.equals("b"), recorder, 2)) {
            assertThat(result.toList()).containsExactly("a", "c");
        }
        assertThat(closed[0]).isTrue();
        assertThat(batches).containsExactly(List.of("a", "c"));
    }
}
