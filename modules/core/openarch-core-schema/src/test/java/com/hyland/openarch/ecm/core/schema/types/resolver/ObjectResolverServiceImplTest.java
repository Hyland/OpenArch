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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ObjectResolverServiceImplTest {

    @Test
    void createsAndConfiguresLegacyResolversFromExplicitFactoryCatalog() {
        var service = new ObjectResolverServiceImpl(List.of(new ObjectResolverFactory("colors", TestingColorResolver::new)));
        var parameters = new HashMap<>(Map.of("mode", "PRIMARY"));

        var resolver = service.getResolver("colors", parameters);

        assertThat(resolver).isInstanceOf(TestingColorResolver.class);
        assertThat(parameters).containsEntry(ObjectResolver.NAME_KEY, "colors");
        assertThat(resolver.fetch("RED")).isEqualTo(TestingColorResolver.PrimaryColor.RED);
        assertThat(service.getResolver("missing", new HashMap<>())).isNull();
        assertThat(service.getResolver(null, new HashMap<>())).isNull();
    }

    @Test
    void returnsNullWhenLegacyResolverConfigurationIsInvalid() {
        var service = new ObjectResolverServiceImpl(List.of(new ObjectResolverFactory("colors", TestingColorResolver::new)));

        assertThat(service.getResolver("colors", new HashMap<>())).isNull();
    }
}
