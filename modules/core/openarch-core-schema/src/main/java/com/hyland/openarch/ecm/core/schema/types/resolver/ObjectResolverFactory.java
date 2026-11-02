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
package com.hyland.openarch.ecm.core.schema.types.resolver;

import java.util.Objects;
import java.util.function.Supplier;

/** A named factory returning a fresh, unconfigured resolver for each request. */
public record ObjectResolverFactory(String name, Supplier<? extends ObjectResolver> factory) {

    public ObjectResolverFactory {
        Objects.requireNonNull(name, "Resolver name must not be null");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Resolver name must not be blank");
        }
        Objects.requireNonNull(factory, "Resolver factory must not be null");
    }
}
