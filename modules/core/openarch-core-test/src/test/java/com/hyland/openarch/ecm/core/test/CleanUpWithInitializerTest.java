/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.PathRef;

@TestMethodOrder(OrderAnnotation.class)
public class CleanUpWithInitializerTest extends SpringRepositoryTest {

    @BeforeEach
    void initializeRepository() {
        new DefaultRepositoryInit().populate(session);
        session.save();
        nextTransaction();
    }

    @Test
    @Order(1)
    public void iCreateADoc() throws Exception {
        DocumentModel doc = session.createDocumentModel("/default-domain/workspaces/", "myWorkspace", SYS_FOLDER);
        doc.setPropertyValue(SYS_TITLE, "My Workspace");
        doc.create();
        session.save();
        nextTransaction();
        assertTrue(session.exists(new PathRef("/default-domain/workspaces/myWorkspace")));
    }

    @Test
    @Order(2)
    public void myWorkspaceIsNotHereAnymore() throws Exception {
        assertTrue(session.exists(new PathRef("/default-domain/workspaces/")));
        assertFalse(session.exists(new PathRef("/default-domain/workspaces/myWorkspace")));
    }

}
