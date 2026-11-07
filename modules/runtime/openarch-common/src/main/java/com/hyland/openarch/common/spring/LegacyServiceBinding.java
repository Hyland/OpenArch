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
package com.hyland.openarch.common.spring;

import java.util.Objects;
import java.util.function.Supplier;

/** Explicit, late-bound exposure of a Spring-owned service to legacy callers. */
public record LegacyServiceBinding<T>(Class<T> serviceType, Supplier<? extends T> service) {

    public LegacyServiceBinding {
        Objects.requireNonNull(serviceType);
        Objects.requireNonNull(service);
    }

    public T resolve() {
        return serviceType.cast(Objects.requireNonNull(service.get(),
                () -> "No Spring service for legacy binding: " + serviceType.getName()));
    }
}
