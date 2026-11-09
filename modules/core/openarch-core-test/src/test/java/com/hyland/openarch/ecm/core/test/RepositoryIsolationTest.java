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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.test.annotation.DirtiesContext;

import com.hyland.openarch.ecm.core.api.PathRef;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class RepositoryIsolationTest extends SpringRepositoryTest {

    @Autowired
    Environment environment;

    private final List<Path> storageDirectories = new ArrayList<>();

    private final List<String> databases = new ArrayList<>();

    @RepeatedTest(2)
    void committedDocumentsDoNotEscapeTheirOwningTestContext() {
        storageDirectories.add(Path.of(environment.getRequiredProperty("nuxeo.binarystores.root")));
        databases.add(environment.getRequiredProperty("nuxeo.mongodb.dbname"));
        assertEquals(ADMIN_USER, session.getPrincipal().getId());
        assertFalse(session.exists(new PathRef("/context-owned")));
        var document = session.createDocumentModel("/", "context-owned", SYS_FILE);
        document.create();
        session.save();
        nextTransaction();
        assertTrue(session.exists(document.getRef()));
    }

    @AfterAll
    void ownedStorageIsDistinctAndRemovedAfterItsContextsClose() {
        assertEquals(2, storageDirectories.stream().distinct().count());
        assertEquals(2, databases.stream().distinct().count());
        storageDirectories.forEach(directory -> assertFalse(Files.exists(directory), directory.toString()));
    }
}
