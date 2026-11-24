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

import java.util.stream.Stream;

/**
 * Where an {@link AbstractBlobGarbageCollector} run keeps the keys it has seen: the candidates for deletion, listed
 * from the blob store, and the keys referenced by the repositories. Implementations decide whether this is done in
 * memory ({@link MemGCStrategy}) or on local disk ({@link DiskGCStrategy}).
 * <p>
 * The cluster-wide protocol that protects blobs written concurrently with a run is independent from the strategy and
 * stays in the collector.
 * <p>
 * A strategy is used by the thread running the garbage collection, in this order: {@link #addCandidate} for each
 * candidate, {@link #finishCandidates}, {@link #addReference} for each referenced key (possibly from other threads
 * than the one adding candidates, but never concurrently with it), {@link #finishReferences}, then
 * {@link #unreferencedCandidates}. {@link #close} ends the run in any case.
 */
public interface GCStrategy extends AutoCloseable {

    /**
     * Records a candidate for deletion.
     */
    void addCandidate(String key);

    /**
     * Ends the candidate listing.
     */
    void finishCandidates();

    /**
     * Reads all the candidates, in no particular order and possibly more than once. The stream must be closed.
     */
    Stream<String> candidates();

    /**
     * Returns whether no candidate was recorded.
     */
    boolean isCandidatesEmpty();

    /**
     * Records a key referenced by a repository. Keys that are not candidates may be recorded or ignored.
     */
    void addReference(String key);

    /**
     * Ends the reference scan.
     */
    void finishReferences();

    /**
     * Streams the candidates that are not referenced. Only valid after {@link #finishReferences}. The stream must be
     * closed, and is sequential.
     */
    Stream<String> unreferencedCandidates();

    /**
     * Releases the resources held by the run.
     */
    @Override
    void close();
}
