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
package com.hyland.openarch.runtime.springboot.framework;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;

/**
 * Exposes the legacy-owned store service without constructing a second set of providers. Resolves the current
 * component on each call because the test harness can replace components between methods.
 */
public class LegacyKeyValueService implements KeyValueService {

    @Override
    public KeyValueStore getKeyValueStore(String name) {
        var runtime = Framework.getRuntime();
        if (runtime == null) {
            throw new IllegalStateException("Legacy key/value service is unavailable before runtime startup");
        }
        // Bypass the runtime's Spring bridge to avoid resolving this facade recursively.
        KeyValueService service = runtime.getComponentManager().getService(KeyValueService.class);
        if (service == null) {
            throw new IllegalStateException("No legacy key/value component is registered");
        }
        return service.getKeyValueStore(name);
    }
}
