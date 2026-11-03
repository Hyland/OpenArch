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
package com.hyland.openarch.ecm.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.Objects;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;

import com.hyland.openarch.ecm.core.schema.ContentModelResource;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;

public class TestCombinedModelContributions {

    @TestConfiguration(proxyBeanMethods = false)
    @Import(TestSQLRepositoryQuery.QueryModel.class)
    static class CombinedModel {
        @Bean
        ContentModelResource repositorySchemas() {
            return model("test-repo-core-types-contrib-schemas.json", false, 0);
        }

        @Bean
        ContentModelResource repositorySchemaPatch() {
            return model("test-repo-core-types-contrib-schemas.patch.json", true, 150);
        }

        @Bean
        ContentModelResource repositoryTypes() {
            return model("test-repo-core-types-contrib-types.json", false, 0);
        }

        @Bean
        ContentModelResource repositoryTypePatch() {
            return model("test-repo-core-types-contrib-types.patch.json", true, 150);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class NoteModel {
        @Bean
        ContentModelResource replacementNoteTypes() {
            return model("test-repo-core-types-note-not-indexable-contrib-types.json", false, 0);
        }

        @Bean
        ContentModelResource replacementNotePatch() {
            return model("test-repo-core-types-note-not-indexable-contrib-types.patch.json", true, 300);
        }
    }

    @ContextConfiguration(classes = CombinedModel.class)
    abstract static class ModelContext extends NativeRepositoryTest {
        @Inject
        protected TypeService typeService;
    }

    @Nested
    class Combined extends ModelContext {
        @Test
        void testCombinedFulltextFixturesUseExplicitOverrides() {
            var manager = typeService.getDefaultSchemaManager();
            assertTrue(manager.getDocumentType("Note").hasSchema("note"));
            assertTrue(manager.getDocumentType("MyDocType").hasSchema("myschema"));
            assertEquals(Set.of("system", "info"), manager.getDocumentType("MyDocType2").getSchemaNames());
            assertTrue(manager.getDocumentType("GovernableFile").hasSchema("info"));
            assertTrue(manager.getDocumentType("GovernableFile").hasMixin("SysGovernable"));
            assertTrue(manager.getDocumentType("Tag").hasSchema("mydublincore"));
        }
    }

    @Nested
    @ContextConfiguration(classes = NoteModel.class)
    class NoteReplacement extends ModelContext {
        @Test
        void testExplicitNoteReplacementDeclaresItsMarkerMixins() {
            var manager = typeService.getDefaultSchemaManager();
            assertEquals(Set.of("system", "sysversionable", "note", "sysfiles"),
                    manager.getDocumentType("Note").getSchemaNames());
            assertTrue(manager.getDocumentType("Note").hasMixin("Publishable"));
            assertTrue(manager.getDocumentType("Note").hasMixin("Commentable"));
        }
    }

    private static ContentModelResource model(String name, boolean patch, int order) {
        return new ContentModelResource(name,
                Objects.requireNonNull(TestCombinedModelContributions.class.getResource("/model/" + name)),
                patch, order);
    }

}
