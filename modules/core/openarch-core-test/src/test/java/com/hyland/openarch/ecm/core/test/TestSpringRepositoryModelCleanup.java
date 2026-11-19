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
package com.hyland.openarch.ecm.core.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;

import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;

import com.hyland.openarch.ecm.core.schema.SchemaManagerDTO;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.dto.ContentModelDTO;
import com.hyland.openarch.ecm.core.schema.dto.PrimaryTypeDTO;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;

@TestMethodOrder(OrderAnnotation.class)
class TestSpringRepositoryModelCleanup extends SpringRepositoryTest {

    private static final String TEST_TYPE = "CleanupTestType";

    @Autowired
    private TypeService types;

    @Autowired
    private ObjectResolverService resolvers;

    @Test
    @Order(1)
    void createsDocumentsUsingATemporaryPersistedModel() {
        String repository = session.getRepositoryName();
        var model = types.getSchemaManager(repository).toContentModel();
        var primaryTypes = new LinkedHashMap<>(model.primaryTypes());
        primaryTypes.put(TEST_TYPE, new PrimaryTypeDTO(null, "SysContent", null, null, null));
        var modified = new ContentModelDTO(model.schemas(), model.types(), model.mixinTypes(), primaryTypes);
        types.setSchemaManager(repository, new SchemaManagerDTO(modified, null, false, resolvers));
        nextTransaction();

        var document = session.createDocumentModel("/", "temporary-model-document", TEST_TYPE);
        document.create();
        session.save();
        assertThat(types.getModelWithVersion(repository).model().primaryTypes()).containsKey(TEST_TYPE);
    }

    @Test
    @Order(2)
    void nextTestSeesTheRestoredModelInMemoryInStorageAndInItsSession() {
        String repository = session.getRepositoryName();
        assertThat(types.getSchemaManager(repository).toContentModel().primaryTypes()).doesNotContainKey(TEST_TYPE);
        assertThat(types.getModelWithVersion(repository).model().primaryTypes()).doesNotContainKey(TEST_TYPE);
        assertThat(session.getSchemaManager().toContentModel().primaryTypes()).doesNotContainKey(TEST_TYPE);
        assertThat(session.query("SELECT * FROM SysContent WHERE sys_name = 'temporary-model-document'")).isEmpty();
    }
}
