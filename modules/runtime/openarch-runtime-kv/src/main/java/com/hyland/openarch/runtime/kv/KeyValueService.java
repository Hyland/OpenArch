/*
 * (C) Copyright 2017-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.runtime.kv;

/**
 * Key/Value Service.
 * <p>
 * This service allows registration and access to {@link KeyValueStore}s to store simple values associated to keys.
 *
 * @since 9.1
 */
public interface KeyValueService {

    /**
     * Gets the Key/Value store with the given name.
     * <p>
     * If the store has no explicit configuration, a separate store is created from the default configuration, with the
     * requested name as its namespace. Subsequent calls with the same name return the same store.
     * <p>
     * The returned store is transactional if it was contributed with {@code transactional="true"}.
     *
     * @param name the store name
     * @return the store with the given name
     * @see KeyValueStoreProviderConfiguration#transactional
     */
    KeyValueStore getKeyValueStore(String name);

}
