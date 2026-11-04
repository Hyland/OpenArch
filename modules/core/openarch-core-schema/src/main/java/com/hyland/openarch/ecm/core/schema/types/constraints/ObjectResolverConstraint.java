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

package com.hyland.openarch.ecm.core.schema.types.constraints;

import static com.hyland.openarch.ecm.core.schema.SchemaManagerConstants.RESOLVER;
import static com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver.NAME_KEY;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.ecm.core.schema.LegacySchemaRuntimeServices;

/**
 * External references are document field with a simple type whose value refers to an external business entity. This
 * constraints ensure some value is a reference of an existing external entity resolved by the underlying resolver :
 * {@link #getResolver()} .
 *
 * @since 7.1
 */
public final class ObjectResolverConstraint extends AbstractConstraint {

    private ObjectResolver resolver;

    public ObjectResolverConstraint(ObjectResolver resolver) {
        super();
        this.resolver = resolver;
    }

    public static ObjectResolverConstraint fromMap(Map<String, Object> map) {
        return fromMap(map, LegacySchemaRuntimeServices::objectResolvers);
    }

    public static ObjectResolverConstraint fromMap(Map<String, Object> map, ObjectResolverService resolverService) {
        Objects.requireNonNull(resolverService, "Object resolver service must not be null");
        return fromMap(map, () -> resolverService);
    }

    private static ObjectResolverConstraint fromMap(Map<String, Object> map,
            Supplier<ObjectResolverService> resolverServices) {
        if (!(map.get(RESOLVER) instanceof Map<?, ?> resolverMap)) {
            return null;
        }
        Map<String, String> parameters = new HashMap<>();
        resolverMap.forEach((k, v) -> parameters.put(Objects.toString(k, null), Objects.toString(v, null)));
        String name = parameters.remove(NAME_KEY);

        ObjectResolver resolver = resolverServices.get().getResolver(name, parameters);
        return new ObjectResolverConstraint(resolver);
    }

    @Override
    public Map<String, Object> toMap() {
        return Map.of(RESOLVER, resolver.toMap());
    }

    public ObjectResolver getResolver() {
        return resolver;
    }

    @Override
    public boolean validate(Object object) {
        if (object == null) {
            return true;
        }
        return resolver.validate(object);
    }

    @Override
    public Description getDescription() {
        Map<String, Object> parameters = Collections.unmodifiableMap(resolver.getParameters());
        return new Description(resolver.getName(), parameters);
    }

    @Override
    public String getMessageKey() {
        return resolver.getConstraintMessageKey();
    }

    @Override
    public List<Object> getMessageParameters(Object invalidValue, Locale locale) {
        return resolver.getConstraintErrorParameters(getComputedInvalidValue(invalidValue), getLocale(locale));
    }

    @Override
    public String getErrorMessage(Object invalidValue, Locale locale) {
        return resolver.getConstraintErrorMessage(getComputedInvalidValue(invalidValue), getLocale(locale));
    }

}
