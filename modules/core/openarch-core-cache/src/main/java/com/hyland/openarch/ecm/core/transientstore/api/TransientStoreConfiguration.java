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
package com.hyland.openarch.ecm.core.transientstore.api;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * A defensive configuration snapshot and optional provider factory. Named overrides may omit a factory to inherit the
 * default; explicit legacy implementation classes remain supported through the provider SPI.
 */
public record TransientStoreConfiguration(TransientStoreConfig descriptor,
        Supplier<? extends TransientStoreProvider> factory) {

    public TransientStoreConfiguration {
        Objects.requireNonNull(descriptor, "Transient store configuration must not be null");
        Objects.requireNonNull(descriptor.getName(), "Transient store name must not be null");
        descriptor = new TransientStoreConfig(descriptor);
    }

    public TransientStoreConfiguration(TransientStoreConfig descriptor) {
        this(descriptor, null);
    }

    public TransientStoreConfig descriptor() {
        return new TransientStoreConfig(descriptor);
    }

    public String name() {
        return descriptor.getName();
    }

    @Override
    public String toString() {
        return "TransientStoreConfiguration[name=" + name() + "]";
    }
}
