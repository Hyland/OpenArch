/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.ecm.core.transientstore.api;

import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import com.hyland.openarch.ecm.core.api.Blob;

/**
 * Service Interface for managing a transient store.
 * <p>
 * Allows to store entries in 2 sub parts: a single blob stored on a file system along with a map of parameters.
 *
 * @since 7.2
 */
public interface TransientStore {

    /**
     * Returns {@code true} if an entry exists with the given {@code key}.
     *
     * @since 7.10
     */
    boolean exists(String key);

    /**
     * Sets {@code parameter} to {@code value} in the entry with the given {@code key}.
     * <p>
     * If entry does not exist a new entry is created. If {@code parameter} already exists in the entry it is
     * overwritten.
     *
     * @since 7.10
     */
    void putParameter(String key, String parameter, Object value);

    /**
     * Gets the value of {@code parameter} in the entry with the given {@code key}.
     * <p>
     * Returns {@code null} if entry or parameter does not exist.
     *
     * @since 7.10
     */
    Object getParameter(String key, String parameter);

    /**
     * Puts {@code parameters} in the entry with the given {@code key}. Overwrites any existing parameter in the entry.
     * <p>
     * If entry does not exist a new entry is created.
     *
     * @since 7.10
     */
    void putParameters(String key, Map<String, Object> parameters);

    /**
     * Same as {@link #putParameters}, but also returns the parameters as they were right before the merge, read
     * atomically with it: no concurrent write to the entry can happen in between.
     * <p>
     * This lets concurrent writers find out which one of them took the entry to a given state, e.g. which one added the
     * last missing item.
     *
     * @return a mutable copy of the parameters before the merge, empty if the entry did not exist or had no
     *         parameter, never {@code null}
     */
    default Map<String, Object> getAndPutParameters(String key, Map<String, Object> parameters) {
        return getAndPutParameters(key, parameters, current -> true);
    }

    /**
     * Same as {@link #getAndPutParameters(String, Map)}, but merges only if {@code condition} holds for the current
     * parameters, evaluated atomically with the merge: no concurrent write to the entry can happen in between.
     * <p>
     * This lets a writer refuse to change an entry once it reached a given state, e.g. once it is complete. The
     * {@code condition} may be evaluated several times, so it must be free of side effects. Since the parameters before
     * the merge are returned, testing {@code condition} on them tells whether the merge happened.
     *
     * @param key        the entry key
     * @param parameters the parameters to merge when {@code condition} returns {@code true}
     * @param condition  a predicate evaluated against the current parameters; {@code true} permits the merge
     * @return a mutable copy of the parameters before the merge (or the current parameters if the merge did not
     *         happen), empty if the entry did not exist or had no parameter, never {@code null}
     * @since HXCS-8946
     */
    default Map<String, Object> getAndPutParameters(String key, Map<String, Object> parameters,
            Predicate<Map<String, Object>> condition) {
        return getAndPutParameters(key, current -> condition.test(current) ? parameters : Map.of());
    }

    /**
     * Same as {@link #getAndPutParameters(String, Map, Predicate)}, but the parameters to merge are computed from the
     * current parameters, atomically with the merge: no concurrent write to the entry can happen in between.
     * <p>
     * This lets a writer merge extra parameters only when its write takes the entry to a given state, e.g. mark an
     * upload as processing in the very write that adds its last missing chunk. {@code parametersUpdateFunction} may be
     * evaluated several times, so it must be free of side effects.
     *
     * @param key                      the entry key
     * @param parametersUpdateFunction computes, from the current parameters, the parameters to merge; an empty map
     *                                 means no merge
     * @return a mutable copy of the parameters before the merge (or the current parameters if the merge did not
     *         happen), empty if the entry did not exist or had no parameter, never {@code null}
     */
    Map<String, Object> getAndPutParameters(String key,
            Function<Map<String, Object>, Map<String, Object>> parametersUpdateFunction);

    /**
     * Gets values of the parameters in the entry with the given {@code key}.
     * <p>
     * Returns {@code null} if entry does not exist.
     *
     * @since 7.10
     */
    Map<String, Object> getParameters(String key);

    /**
     * Associates {@code blob} with the entry with the given {@code key}. Pass {@code null} to clear any existing blob.
     * <p>
     * If entry does not exist a new entry is created.
     *
     * @since 7.10
     */
    void putBlob(String key, Blob blob);

    /**
     * Gets the blob associated with the entry with the given {@code key}.
     * <p>
     * Returns {@code null} if entry does not exist or has no blob.
     *
     * @since 7.10
     */
    Blob getBlob(String key);

    /**
     * Returns the size of the blob associated with the entry with the given {@code key}, or {@code 0} if the entry
     * does not exist or has no blob.
     *
     * @since 7.10
     */
    long getSize(String key);

    /**
     * Returns {@code true} if the entry with the given {@code key} is ready.
     *
     * @since 7.10
     */
    boolean isCompleted(String key);

    /**
     * Marks the entry with the given {@code key} as ready.
     * <p>
     * If entry does not exist a new entry is created.
     *
     * @since 7.10
     */
    void setCompleted(String key, boolean completed);

    /**
     * Removes entry with the given {@code key}.
     * <p>
     * Has no effect if entry does not exist.
     */
    void remove(String key);

    /**
     * Releases the entry with the given {@code key} by applying the {@code secondLevelTTL}.
     * Call this after a blob has been transferred to permanent storage so the entry survives only
     * long enough for clients to poll the attach status.
     * <p>
     * Has no effect if entry does not exist.
     */
    void release(String key);

}
