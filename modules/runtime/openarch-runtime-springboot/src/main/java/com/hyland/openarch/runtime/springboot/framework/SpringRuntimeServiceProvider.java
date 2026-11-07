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

import java.util.Map;
import java.util.List;
import java.util.HashMap;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.ServiceProvider;

/**
 * Temporary, explicit service bridge. It does not search the application context or construct fallback services.
 */
public class SpringRuntimeServiceProvider implements ServiceProvider {

    private final Map<Class<?>, Object> services;

    private final Map<Class<?>, LegacyServiceBinding<?>> bindings;

    public SpringRuntimeServiceProvider(Map<Class<?>, Object> services) {
        this(services, List.of());
    }

    public SpringRuntimeServiceProvider(Map<Class<?>, Object> services, List<LegacyServiceBinding<?>> bindings) {
        services.forEach((type, service) -> type.cast(service));
        this.services = Map.copyOf(services);
        var mapped = new HashMap<Class<?>, LegacyServiceBinding<?>>();
        for (var binding : bindings) {
            if (services.containsKey(binding.serviceType())
                    || mapped.putIfAbsent(binding.serviceType(), binding) != null) {
                throw new IllegalStateException("Duplicate legacy Spring service binding: "
                        + binding.serviceType().getName());
            }
        }
        this.bindings = Map.copyOf(mapped);
    }

    @Override
    public <T> T getService(Class<T> serviceClass) {
        var binding = bindings.get(serviceClass);
        if (binding != null) {
            return serviceClass.cast(binding.resolve());
        }
        return serviceClass.cast(services.get(serviceClass));
    }
}
