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
package com.hyland.openarch.ecm.core.blob;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Keeps the state of a blob garbage collection run in memory: the candidates in a set, and the referenced keys in the
 * map of keys marked as in use, which writers share with the run. The memory used is proportional to the number of
 * candidates and referenced candidates.
 */
public class MemGCStrategy implements GCStrategy {

    private final Map<String, String> marked;

    private Set<String> candidates = new HashSet<>();

    /**
     * Creates the strategy of a run.
     *
     * @param marked the thread-safe map of the keys marked as in use by the run
     */
    public MemGCStrategy(Map<String, String> marked) {
        this.marked = marked;
    }

    @Override
    public void addCandidate(String key) {
        candidates.add(key);
    }

    @Override
    public void finishCandidates() {
        // nothing to do
    }

    @Override
    public Stream<String> candidates() {
        return candidates.stream();
    }

    @Override
    public boolean isCandidatesEmpty() {
        return candidates.isEmpty();
    }

    @Override
    public void addReference(String key) {
        marked.putIfAbsent(key, AbstractBlobGarbageCollector.MARK_IN_USE);
    }

    @Override
    public void finishReferences() {
        // nothing to do
    }

    @Override
    public Stream<String> unreferencedCandidates() {
        return candidates.stream().filter(key -> !marked.containsKey(key));
    }

    @Override
    public void close() {
        candidates = Set.of();
    }
}
