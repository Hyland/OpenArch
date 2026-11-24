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

import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Stream utilities.
 */
public class StreamUtils {

    private StreamUtils() {
        // utility class
    }

    /**
     * Streams the items of {@code items} that pass {@code filter}, after a per-batch action. The items that pass the
     * filter are grouped in batches of at most {@code batchSize}, in order, and each batch is handed to
     * {@code batchAction}, which may remove items from the (mutable, ordered) set it receives, typically to apply a
     * check that is cheaper to do for many items at once, like a bulk lookup. The items left in the batch are streamed
     * in the order of the source. Only one batch is held in memory. Closing the returned stream closes the input.
     *
     * @param items the items to process
     * @param filter tells whether an item is kept, items for which it returns false are skipped
     * @param batchAction applied to each batch before its items are streamed
     * @param batchSize the maximum number of items passed at once to {@code batchAction}, must be positive
     * @return the filtered items
     */
    public static <T> Stream<T> batchFilter(Stream<T> items, Predicate<? super T> filter,
            Consumer<Set<T>> batchAction, int batchSize) {
        Iterator<T> filtered = batchFilter(items.iterator(), filter, batchAction, batchSize);
        return StreamSupport.stream(
                Spliterators.spliteratorUnknownSize(filtered, Spliterator.ORDERED | Spliterator.NONNULL), false)
                            .onClose(items::close);
    }

    /**
     * Same as {@link #batchFilter(Stream, Predicate, Consumer, int)} for iterators. The caller is responsible for
     * closing the underlying source, if any.
     */
    public static <T> Iterator<T> batchFilter(Iterator<T> source, Predicate<? super T> filter,
            Consumer<Set<T>> batchAction, int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive: " + batchSize);
        }
        return new Iterator<>() {
            private Iterator<T> batch = Collections.emptyIterator();

            @Override
            public boolean hasNext() {
                while (!batch.hasNext() && source.hasNext()) {
                    // a linked set keeps the order of the source for deterministic processing
                    Set<T> batchItems = new LinkedHashSet<>();
                    while (batchItems.size() < batchSize && source.hasNext()) {
                        T item = source.next();
                        if (filter.test(item)) {
                            batchItems.add(item);
                        }
                    }
                    batchAction.accept(batchItems);
                    batch = batchItems.iterator();
                }
                return batch.hasNext();
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                return batch.next();
            }
        };
    }

    /**
     * Streams the elements that are in {@code items} but not in {@code excluded}, in a single lazy merge pass using
     * constant memory. Both streams must be sorted in strictly ascending order according to {@code comparator} (the
     * order is not checked here). Elements must not be null, a {@link NullPointerException} is thrown otherwise.
     * Closing the returned stream closes both inputs.
     *
     * @param items the sorted elements to filter
     * @param excluded the sorted elements to remove from {@code items}
     * @param comparator the order of both streams; elements comparing as equal are considered the same
     * @return the sorted difference
     */
    public static <T> Stream<T> sortedDifference(Stream<T> items, Stream<T> excluded, Comparator<? super T> comparator) {
        Iterator<T> difference = sortedDifference(items.iterator(), excluded.iterator(), comparator);
        return StreamSupport.stream(
                Spliterators.spliteratorUnknownSize(difference, Spliterator.ORDERED | Spliterator.NONNULL), false)
                            .onClose(() -> {
                                try {
                                    items.close();
                                } finally {
                                    excluded.close();
                                }
                            });
    }

    /**
     * Same as {@link #sortedDifference(Stream, Stream, Comparator)} for iterators. The caller is responsible for closing
     * the underlying sources, if any.
     */
    public static <T> Iterator<T> sortedDifference(Iterator<T> items, Iterator<T> excluded,
            Comparator<? super T> comparator) {
        return new Iterator<>() {
            private T excludedItem = excluded.hasNext() ? Objects.requireNonNull(excluded.next()) : null;

            private T next;

            @Override
            public boolean hasNext() {
                while (next == null && items.hasNext()) {
                    T item = Objects.requireNonNull(items.next());
                    while (excludedItem != null && comparator.compare(excludedItem, item) < 0) {
                        excludedItem = excluded.hasNext() ? Objects.requireNonNull(excluded.next()) : null;
                    }
                    if (excludedItem == null || comparator.compare(excludedItem, item) != 0) {
                        next = item;
                    }
                }
                return next != null;
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                T result = next;
                next = null;
                return result;
            }
        };
    }
}
