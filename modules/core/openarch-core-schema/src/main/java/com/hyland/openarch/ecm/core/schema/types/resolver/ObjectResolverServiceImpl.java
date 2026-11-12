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

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Immutable resolver catalog independent of XML registration and runtime lookup. */
public class ObjectResolverServiceImpl implements ObjectResolverService {

    private static final Logger log = LogManager.getLogger(ObjectResolverServiceImpl.class);

    private final Map<String, ObjectResolverFactory> factories;

    public ObjectResolverServiceImpl(Collection<ObjectResolverFactory> factories) {
        var byName = new HashMap<String, ObjectResolverFactory>();
        for (ObjectResolverFactory factory : factories) {
            if (byName.putIfAbsent(factory.name(), factory) != null) {
                throw new IllegalArgumentException("Duplicate object resolver: " + factory.name());
            }
        }
        this.factories = Map.copyOf(byName);
    }

    @Override
    public ObjectResolver getResolver(String type, Map<String, String> parameters) {
        if (type == null) {
            return null;
        }
        ObjectResolverFactory factory = factories.get(type);
        if (factory == null) {
            return null;
        }
        ObjectResolver resolver = Objects.requireNonNull(factory.factory().get());
        var configuration = new HashMap<>(parameters);
        configuration.put(ObjectResolver.NAME_KEY, type);
        try {
            resolver.configure(configuration);
        } catch (IllegalArgumentException e) {
            log.info("Unable to configure {} with parameters {}", resolver.getClass().getCanonicalName(), configuration,
                    e);
            return null;
        }
        return resolver;
    }
}
