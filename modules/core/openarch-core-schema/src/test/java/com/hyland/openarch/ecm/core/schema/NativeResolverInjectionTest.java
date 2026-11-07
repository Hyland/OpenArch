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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.ecm.core.schema.dto.ConstraintsDTO;
import com.hyland.openarch.ecm.core.schema.dto.ContentModelDTO;
import com.hyland.openarch.ecm.core.schema.dto.ModelMapCodec;
import com.hyland.openarch.ecm.core.schema.types.constraints.ObjectResolverConstraint;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.TestingColorResolver;
import com.hyland.openarch.ecm.core.schema.validation.SchemaValidationException;

class NativeResolverInjectionTest {

    private static final ObjectResolverService RESOLVERS = (name, parameters) -> {
        if (!"colors".equals(name)) {
            return null;
        }
        var resolver = new TestingColorResolver();
        var configuration = new HashMap<>(parameters);
        configuration.put("name", name);
        resolver.configure(configuration);
        return resolver;
    };

    @Test
    void buildsConstraintsUsingAnExplicitResolverService() {
        var dto = ConstraintsDTO.fromMap(Map.of("minLength", 1, "resolver",
                Map.of("name", "colors", "mode", "PRIMARY")));
        var constraints = dto.toConstraints(RESOLVERS);
        assertEquals(2, constraints.size());
        var resolver = constraints.stream().filter(ObjectResolverConstraint.class::isInstance)
                                  .map(ObjectResolverConstraint.class::cast).findFirst().orElseThrow();
        assertTrue(resolver.validate("RED"));
        assertFalse(resolver.validate("GREEN"));
    }

    @Test
    void offlineConstraintBuildersRejectResolverConstraintsWithoutAnOwner() {
        assertEquals(1, ConstraintsDTO.fromMap(Map.of("minLength", 1)).toConstraints().size());
        var dto = ConstraintsDTO.fromMap(Map.of("resolver", Map.of("name", "colors", "mode", "PRIMARY")));
        var failure = assertThrows(IllegalArgumentException.class, dto::toConstraints);
        assertTrue(failure.getMessage().contains("Object resolver service must be supplied"));
        assertThrows(SchemaValidationException.class, () -> new SchemaManagerDTO(model(), null, false));
    }

    @Test
    void constructsAndReconstructsTheSchemaWithoutGlobalLookup() {
        var manager = new SchemaManagerDTO(model(), new ArrayList<>(), false, RESOLVERS);
        var resolver = manager.getType("nativeColor").getObjectResolver();
        assertNotNull(resolver);
        assertTrue(resolver.validate("BLUE"));
        var restored = new SchemaManagerDTO(manager.toContentModel(), new ArrayList<>(), false, RESOLVERS);
        assertEquals(manager.toContentModel(), restored.toContentModel());
        assertFalse(restored.getType("nativeColor").getObjectResolver().validate("ORANGE"));
    }

    @Test
    void retainsStrictMissingResolverValidation() {
        assertThrows(SchemaValidationException.class,
                () -> new SchemaManagerDTO(model(), new ArrayList<>(), false, (name, parameters) -> null));
    }

    @Test
    void retainsOptionalBootstrapResolverBehavior() {
        var manager = new SchemaManagerDTO(model(), new ArrayList<>(), false, true, (name, parameters) -> null);
        assertNotNull(manager.getType("nativeColor"));
        assertTrue(manager.getType("nativeColor").getConstraints().stream()
                          .noneMatch(ObjectResolverConstraint.class::isInstance));
    }

    private static ContentModelDTO model() {
        return ModelMapCodec.read(Map.of(
                "types", Map.of("nativeColor", Map.of("extends", "string", "constraints",
                        Map.of("resolver", Map.of("name", "colors", "mode", "PRIMARY")))),
                "primaryTypes", Map.of("SysContent", Map.of())), new ArrayList<>());
    }
}
