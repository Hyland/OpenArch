/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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

import static com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver.NAME_KEY;

import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Legacy resolver construction semantics, independent of component registration.
 *
 * @since 7.1
 */
public class ObjectResolverServiceImpl implements ObjectResolverService {

    private static final Logger log = LogManager.getLogger(ObjectResolverServiceImpl.class);

    private final Map<String, Class<? extends ObjectResolver>> resolverClasses;

    public ObjectResolverServiceImpl(Map<String, Class<? extends ObjectResolver>> resolverClasses) {
        this.resolverClasses = Map.copyOf(resolverClasses);
    }

    @Override
    public ObjectResolver getResolver(String type, Map<String, String> parameters) {
        if (type == null) {
            return null;
        }
        Class<? extends ObjectResolver> resolverClass = resolverClasses.get(type);
        if (resolverClass == null) {
            return null;
        }
        ObjectResolver resolver = null;
        try {
            resolver = resolverClass.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            log.warn(String.format("Unable to instanciate %s - missing public constructor with no param",
                    resolverClass.getCanonicalName()));
            return null;
        }
        parameters.put(NAME_KEY, type);
        try {
            resolver.configure(parameters);
        } catch (IllegalArgumentException e) {
            log.info(String.format("Unable to configure %s with parameters %s", resolverClass.getCanonicalName(),
                    parameters));
            return null;
        }
        return resolver;
    }

}
