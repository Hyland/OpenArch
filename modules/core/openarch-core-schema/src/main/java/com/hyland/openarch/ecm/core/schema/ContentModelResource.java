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
package com.hyland.openarch.ecm.core.schema;

import java.net.URL;
import java.util.Objects;

/**
 * An explicitly resolved model fragment or patch. The URL retains its contributing module's resource origin; the id
 * identifies the contribution, not its resource path. Native patch order is ascending order, then id.
 */
public record ContentModelResource(String id, URL resource, boolean patch, int order) {

    public ContentModelResource {
        Objects.requireNonNull(id, "Model contribution id must not be null");
        if (id.isBlank()) {
            throw new IllegalArgumentException("Model contribution id must not be blank");
        }
        Objects.requireNonNull(resource, "Model resource must not be null");
    }

    public ContentModelResource(String id, URL resource, boolean patch) {
        this(id, resource, patch, 0);
    }
}
