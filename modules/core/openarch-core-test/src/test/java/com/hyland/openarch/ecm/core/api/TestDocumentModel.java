/*
 * (C) Copyright 2011-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.ecm.core.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.ContextConfiguration;
import com.hyland.openarch.ecm.core.NativeRepositoryValueModelTestConfiguration;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;

@ContextConfiguration(classes = NativeRepositoryValueModelTestConfiguration.class)
public class TestDocumentModel extends NativeRepositoryTest {

    /**
     * Tests on a DocumentModel that hasn't been created in the session yet.
     */
    @Test
    public void testDocumentModelNotYetCreated() {
        DocumentModel doc = session.createDocumentModel("/", "doc", SYS_FILE);
        assertTrue(doc.isCheckedOut());
        assertEquals(Long.valueOf(0), doc.getVersion()); // null for DocumentModelImpl
    }

    @Test
    public void testContextDataOfCreatedDocument() {
        DocumentModel doc = session.createDocumentModel("/", "doc", SYS_FILE);
        doc.putContextData("key", "value");
        doc.create();
        assertEquals("value", doc.getContextData("key"));
    }

    /**
     * NXP-21866
     */
    @Test
    public void testUIDAndPathOfCreatedDocument() {
        DocumentModel doc = session.createDocumentModel("/", "doc", SYS_FILE);
        doc.create();
        assertNotNull(doc.getId());
        assertEquals("/doc", doc.getPathAsString());
    }

    @Test
    public void forbidSlashOnCreate() {
        assertThrows(IllegalArgumentException.class, () -> session.createDocumentModel("/", "doc/doc", SYS_FILE));
    }

    @Test
    public void forbidSlashOnMove() {
        DocumentModel doc = session.createDocumentModel("/", "doc", SYS_FILE);
        doc.create();
        assertThrows(IllegalArgumentException.class, () -> session.move(doc.getRef(), new PathRef("/"), "toto/tata"));
    }

    @Test
    public void forbidSlashOnCopy() {
        DocumentModel doc = session.createDocumentModel("/", "doc", SYS_FILE);
        doc.create();
        assertThrows(IllegalArgumentException.class, () -> session.copy(doc.getRef(), new PathRef("/"), "toto/tata"));
    }

}
