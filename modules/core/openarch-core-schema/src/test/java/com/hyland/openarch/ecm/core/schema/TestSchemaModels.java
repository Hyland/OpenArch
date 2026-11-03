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

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.hyland.openarch.ecm.core.schema.dto.ContentModelDTO;
import com.hyland.openarch.ecm.core.schema.types.resolver.DefaultObjectResolverService;

public final class TestSchemaModels {

    private TestSchemaModels() {
    }

    public static URL resource(String path) {
        return Objects.requireNonNull(TestSchemaModels.class.getResource("/" + path), "Missing test resource: " + path);
    }

    public static SchemaManager compose(String... names) {
        var resources = new ArrayList<ContentModelResource>();
        resources.add(new ContentModelResource("root", resource("model/test-root-type.json"), false));
        for (String name : names) {
            resources.add(new ContentModelResource(name, resource("model/" + name), name.endsWith(".patch.json"),
                    resources.size()));
        }
        return ModelComposer.compose(ContentModelDTO.empty(), resources, new DefaultObjectResolverService(List.of()));
    }
}
