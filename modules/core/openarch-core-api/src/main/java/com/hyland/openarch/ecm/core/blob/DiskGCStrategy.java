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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.code.externalsorting.ExternalSort;
import com.hyland.openarch.common.utils.StreamUtils;
import com.hyland.openarch.ecm.core.blob.binary.BlobGCOptions;
import com.hyland.openarch.ecm.core.blob.binary.BlobKeySlot;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the state of a blob garbage collection run in sorted files on local disk, instead of in memory (see
 * {@link MemGCStrategy}).
 * <p>
 * The run directory ({@code <java.io.tmpdir>/blobgc/<provider>/<run counter>}, created by the strategy and
 * removed on close; leftovers of earlier runs of the same provider, e.g. after a crash, are removed on creation)
 * contains:
 * <ul>
 * <li>{@code candidates.txt}: the candidate keys, as listed from the blob store, in no particular order and possibly
 * with duplicates; written by {@link #addCandidate}, until {@link #finishReferences()} sorts it.
 * <li>{@code live.txt}: the keys referenced by the repositories, written by {@link #addReference}; also sorted by
 * {@link #finishReferences()}.
 * <li>{@code candidates.sorted.txt} and {@code live.sorted.txt}: the sorted, duplicate-free versions of the above, which
 * replace them; they are merged by {@link #unreferencedCandidates()} (the unsorted files are deleted once sorted).
 * <li>{@code tmp-candidates.txt} and {@code tmp-live.txt}: temporary directories holding the chunks of the external
 * sort, which are removed as soon as the sort is done.
 * <li>{@code manifest.json}: a description of the run (provider, run counter, slot, start time, counts and state),
 * for inspection and diagnosis only; it is never read back.
 * </ul>
 * Key files are UTF-8
 * text with one key per line, separated by LF; keys containing a line separator cannot be represented and are left
 * out (a key that is not a candidate is never deleted, and a reference that cannot be a candidate is irrelevant).
 * <p>
 * The files are sorted with {@link String#compareTo}, and the unreferenced candidates are then computed by a streaming
 * merge of the two sorted files. A run is never resumed: it is deleted when closed, successfully or not.
 * <p>
 * The state recorded in the manifest only moves forward, each transition being written when the step starts:
 * <ol>
 * <li>{@code LISTING}: on creation; candidates are being written.
 * <li>{@code SCANNING}: after {@link #finishCandidates()}; references are being written.
 * <li>{@code SORTING}: at the start of {@link #finishReferences()}; both files are sorted.
 * <li>{@code SWEEPING}: the run is ready and {@link #unreferencedCandidates()} can be consumed.
 * </ol>
 * A failure leaves the last state reached in the manifest, but the directory is removed on close anyway.
 */
public class DiskGCStrategy implements GCStrategy {

    private static final Logger log = LogManager.getLogger(DiskGCStrategy.class);

    private static final String CANDIDATES = "candidates.txt";

    private static final String CANDIDATES_SORTED = "candidates.sorted.txt";

    private static final String LIVE = "live.txt";

    private static final String LIVE_SORTED = "live.sorted.txt";

    private static final String MANIFEST = "manifest.json";
    /** Id of the blob provider being collected. */
    private static final String MANIFEST_PROVIDER_ID = "providerId";
    /** Counter of the GC run for this provider. */
    private static final String MANIFEST_RUN_COUNTER = "runCounter";
    /** Key slot covered by the run. */
    private static final String MANIFEST_SLOT = "slot";
    /** ISO-8601 time at which the run started. */
    private static final String MANIFEST_STARTED_AT = "startedAt";
    /** Number of candidate keys listed from the blob store. */
    private static final String MANIFEST_CANDIDATES = "candidates";
    /** Number of keys referenced by the repository. */
    private static final String MANIFEST_REFERENCES = "references";
    /** Number of keys skipped because they cannot be stored one per line. */
    private static final String MANIFEST_SKIPPED_KEYS = "skippedKeys";
    /** Number of distinct keys in the sorted candidates file. */
    private static final String MANIFEST_CANDIDATES_SORTED = "candidatesSorted";
    /** Number of distinct keys in the sorted references file. */
    private static final String MANIFEST_REFERENCES_SORTED = "referencesSorted";
    /** Current state of the run. */
    private static final String MANIFEST_STATE = "state";

    /** Candidate keys are being listed from the blob store. */
    private static final String STATE_LISTING = "LISTING";
    /** Candidates are complete; the keys referenced by the repository are being written. */
    private static final String STATE_SCANNING = "SCANNING";
    /** Both key files are being sorted. */
    private static final String STATE_SORTING = "SORTING";
    /** The files are ready and unreferenced candidates are being streamed to the sweep. */
    private static final String STATE_SWEEPING = "SWEEPING";

    /** Name of the root directory, under {@code java.io.tmpdir}, of all run directories. */
    private static final String ROOT_DIR_NAME = "blobgc";

    private static final Comparator<String> COMPARATOR = String::compareTo;

    private static final JsonMapper MAPPER = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private Path dir;

    private final Map<String, Object> manifest = new LinkedHashMap<>();

    private final BlobGCOptions options;

    private BufferedWriter candidatesWriter;

    private BufferedWriter liveWriter;

    private long candidatesCount;

    private long liveCount;

    private long skippedCount;

    /**
     * Creates the run directory under the deterministic default root {@code <java.io.tmpdir>/blobgc}.
     */
    public DiskGCStrategy(String providerId, String runCounter, BlobKeySlot slot, BlobGCOptions options) {
        this(Path.of(System.getProperty("java.io.tmpdir"), ROOT_DIR_NAME), providerId, runCounter, slot, options);
    }

    /**
     * Creates the run directory {@code baseDir/<provider>/<run counter>}, after removing the leftovers of earlier runs
     * of the same provider (which is why {@code baseDir} must be stable across runs).
     */
    DiskGCStrategy(Path baseDir, String providerId, String runCounter, BlobKeySlot slot, BlobGCOptions options) {
        this.options = options;
        Path providerDir = baseDir.resolve(sanitize(providerId));
        try {
            removeStaleRuns(providerDir);
            Files.createDirectories(providerDir);
            dir = Files.createDirectory(providerDir.resolve(sanitize(runCounter)));
            candidatesWriter = Files.newBufferedWriter(dir.resolve(CANDIDATES), UTF_8);
            liveWriter = Files.newBufferedWriter(dir.resolve(LIVE), UTF_8);
            manifest.put(MANIFEST_PROVIDER_ID, providerId);
            manifest.put(MANIFEST_RUN_COUNTER, runCounter);
            manifest.put(MANIFEST_SLOT, slot.toString());
            manifest.put(MANIFEST_STARTED_AT, Instant.now().toString());
            writeManifest(STATE_LISTING);
        } catch (IOException e) {
            close();
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            // the constructor doesn't return, so the caller can't close us
            close();
            throw e;
        }
    }

    /** Makes a provider id safe to use in a directory name; rejects names starting with a dot ({@code .}, {@code ..}, hidden). */
    private static String sanitize(String s) {
        if (s.startsWith(".")) {
            throw new IllegalArgumentException("Invalid name for a blob GC directory: " + s);
        }
        return s.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /** Checks that a key can be stored as one line, i.e. is non-empty and contains no line separator. */
    private static boolean isSafe(String key) {
        return !key.isEmpty() && !key.contains("\n") && !key.contains("\r");
    }

    public Path getDirectory() {
        return dir;
    }

    @Override
    public boolean isCandidatesEmpty() {
        return candidatesCount == 0;
    }

    @Override
    public void addCandidate(String key) {
        if (add(candidatesWriter, key)) {
            candidatesCount++;
        }
    }

    @Override
    public void addReference(String key) {
        if (add(liveWriter, key)) {
            liveCount++;
        }
    }

    /** Writes a key as a line, or counts and skips it if it cannot be represented; returns whether it was written. */
    private boolean add(BufferedWriter writer, String key) {
        if (!isSafe(key)) {
            skippedCount++;
            log.warn("Ignoring blob key that cannot be stored in a sorted file: {}", key.replaceAll("\\R", "?"));
            return false;
        }
        try {
            writer.write(key);
            writer.write('\n');
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return true;
    }

    /**
     * Ends the candidate listing; the candidates can then be read, unsorted, with {@link #candidates}.
     */
    @Override
    public void finishCandidates() {
        try {
            candidatesWriter.close();
            candidatesWriter = null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        manifest.put(MANIFEST_CANDIDATES, candidatesCount);
        writeManifest(STATE_SCANNING);
    }

    /**
     * Reads all the candidates, in no particular order and possibly more than once. The stream must be closed.
     */
    @Override
    public Stream<String> candidates() {
        return lines(dir.resolve(CANDIDATES));
    }

    /**
     * Ends the reference scan, then sorts both files.
     */
    @Override
    public void finishReferences() {
        try {
            liveWriter.close();
            liveWriter = null;
            manifest.put(MANIFEST_REFERENCES, liveCount);
            manifest.put(MANIFEST_SKIPPED_KEYS, skippedCount);
            writeManifest(STATE_SORTING);
            long t0 = System.nanoTime();
            long candidates = sort(CANDIDATES, CANDIDATES_SORTED);
            long live = sort(LIVE, LIVE_SORTED);
            log.info("Sorted {} candidates and {} references in {}ms", candidates, live,
                    (System.nanoTime() - t0) / 1_000_000);
            manifest.put(MANIFEST_CANDIDATES_SORTED, candidates);
            manifest.put(MANIFEST_REFERENCES_SORTED, live);
            writeManifest(STATE_SWEEPING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Sorts a raw key file into a sorted file, dropping duplicates and then the raw file; returns the number of keys.
     */
    private long sort(String rawName, String sortedName) throws IOException {
        Path in = dir.resolve(rawName);
        Path out = dir.resolve(sortedName);
        Path tmp = Files.createDirectories(dir.resolve("tmp-" + rawName));
        List<File> chunks;
        try (BufferedReader reader = Files.newBufferedReader(in, UTF_8)) {
            chunks = ExternalSort.sortInBatch(reader, Math.max(Files.size(in), 1), COMPARATOR, options.diskMaxTmpFiles(),
                    options.diskMaxMemory(), UTF_8, tmp.toFile(), true, 0, false, false);
        }
        long count = ExternalSort.mergeSortedFiles(chunks, out.toFile(), COMPARATOR, UTF_8, true,
                false, false);
        deleteDirectory(tmp);
        Files.delete(in);
        return count;
    }

    /**
     * Streams the candidates that are not referenced, in sorted order. Only valid after {@link #finishReferences}.
     * Fails before returning if a sorted file is not strictly ascending, since a mismatched merge could otherwise
     * report referenced keys as unreferenced. The stream is sequential and must be closed.
     */
    @Override
    public Stream<String> unreferencedCandidates() {
        Stream<String> candidates = checkedLines(CANDIDATES_SORTED);
        Stream<String> live = null;
        try {
            live = checkedLines(LIVE_SORTED);
            return StreamUtils.sortedDifference(candidates, live, COMPARATOR);
        } catch (RuntimeException e) {
            // nothing is returned, so the caller can't close the streams
            candidates.close();
            if (live != null) {
                live.close();
            }
            throw e;
        }
    }

    /** Records the state in the manifest and rewrites {@code manifest.json}. */
    private void writeManifest(String state) {
        manifest.put(MANIFEST_STATE, state);
        MAPPER.writeValue(dir.resolve(MANIFEST).toFile(), manifest);
    }

    /**
     * Closes everything and removes the run directory.
     */
    @Override
    public void close() {
        for (BufferedWriter w : new BufferedWriter[] { candidatesWriter, liveWriter }) {
            if (w != null) {
                try {
                    w.close();
                } catch (IOException e) {
                    log.warn("Failed to close blob GC writer in {}", dir, e);
                }
            }
        }
        candidatesWriter = null;
        liveWriter = null;
        if (dir != null) {
            deleteDirectory(dir);
        }
    }

    /**
     * Deletes the run directories left over by earlier runs of the same provider. A run removes its own directory when
     * it is closed, so this only finds something after a crash or kill, where {@link #close()} never ran.
     */
    private static void removeStaleRuns(Path providerDir) {
        if (Files.exists(providerDir)) {
            log.warn("Removing leftover blob GC run directory {}", providerDir);
            deleteDirectory(providerDir);
        }
    }

    /** Deletes a directory recursively; a failure is logged, not thrown. */
    private static void deleteDirectory(Path path) {
        try {
            FileUtils.deleteDirectory(path.toFile());
        } catch (IOException e) {
            log.warn("Failed to delete blob GC directory {}", path, e);
        }
    }

    /** Streams the lines of a key file; closing the stream closes the file. */
    private Stream<String> lines(Path path) {
        try {
            return Files.lines(path, UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Validates a sorted key file in a first pass, failing if a key is empty or not strictly greater than the previous
     * one, then returns its lines. Uses constant memory.
     */
    private Stream<String> checkedLines(String name) {
        Path path = dir.resolve(name);
        checkSorted(path);
        return lines(path);
    }

    /** Reads a whole sorted key file, failing if a key is empty or not strictly greater than the previous one. */
    private void checkSorted(Path path) {
        String[] previous = new String[1];
        try (Stream<String> checked = lines(path)) {
            checked.forEach(line -> {
                if (line.isEmpty() || previous[0] != null && COMPARATOR.compare(previous[0], line) >= 0) {
                    throw new IllegalStateException(
                            "Invalid sorted blob key file " + path + ": '" + line + "' after '" + previous[0] + "'");
                }
                previous[0] = line;
            });
        }
    }

}
