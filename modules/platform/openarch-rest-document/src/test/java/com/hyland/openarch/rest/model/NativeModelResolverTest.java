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
package com.hyland.openarch.rest.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.dto.ContentModelDTO;
import com.hyland.openarch.ecm.core.schema.types.constraints.ObjectResolverConstraint;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolver;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.runtime.api.Framework;

import tools.jackson.databind.ObjectMapper;

class NativeModelResolverTest {

    @Test
    void persistedAndUpdatedModelsUseTheirReceivingContextResolvers() throws Exception {
        var mapper = new ObjectMapper();
        var model = mapper.readValue("""
                {"schemas":{"owned":{"prefix":"owned","fields":{"owned_reference":{
                    "type":"string","constraints":{"resolver":{"name":"owned","validation":false}}
                }}}}}
                """, ContentModelDTO.class);
        var empty = mapper.readValue("{}", ContentModelDTO.class);
        try (var legacy = mockStatic(Framework.class)) {
            for (int i = 0; i < 2; i++) {
                var resolver = mock(ObjectResolver.class);
                var resolvers = mock(ObjectResolverService.class);
                when(resolvers.getResolver("owned", Map.of("validation", "false"))).thenReturn(resolver);
                new ApplicationContextRunner().withUserConfiguration(ModelManager.class)
                        .withBean(TypeService.class, () -> mock(TypeService.class))
                        .withBean(ObjectResolverService.class, () -> resolvers)
                        .withPropertyValues("openarch.runtime.mode=native").run(context -> {
                            assertThat(context).hasNotFailed();
                            var manager = context.getBean(ModelManager.class);
                            assertResolver(manager.asSchemaManager(model), resolver);
                            assertResolver(manager.createSchemaManager(empty, model, false), resolver);
                        });
            }
            legacy.verifyNoInteractions();
        }
    }

    private void assertResolver(SchemaManager schema, ObjectResolver resolver) {
        assertThat(schema.getSchema("owned").getField("owned_reference").getConstraints())
                .filteredOn(ObjectResolverConstraint.class::isInstance)
                .singleElement().satisfies(constraint ->
                        assertThat(((ObjectResolverConstraint) constraint).getResolver()).isSameAs(resolver));
    }
}
