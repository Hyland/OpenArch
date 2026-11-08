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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.async.tasks.TaskStatus.State.COMPLETED;
import static com.hyland.openarch.async.tasks.TaskStatus.State.UNKNOWN;
import static com.hyland.openarch.async.tasks.executors.SetPropertiesBatchTaskProcessor.BATCH_SET_PROPERTIES_TASK_NAME;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ContextConfiguration;

import com.hyland.openarch.ecm.core.RepositoryValueModelTestConfiguration;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.ACL;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.KeyValueStore;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(OrderAnnotation.class)
@ContextConfiguration(classes = RepositoryValueModelTestConfiguration.class)
class RepositoryCleanupTest extends SpringRepositoryTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    KeyValueService keyValues;

    private ApplicationContext originalContext;

    private ACL originalRootAcl;

    private KeyValueStore originalStore;

    private Path blobPath;

    private String taskId;

    private final List<DocumentRef> committedDocuments = new ArrayList<>();

    @Test
    @Order(1)
    void commitTreeVersionsPlacelessDocumentsAndRootPermissions() throws Exception {
        originalContext = context;
        originalRootAcl = session.getRootDocument().getLocalACL().clone();
        var file = session.createDocumentModel("/", "cleanup-file", "MyFile");
        file.setPropertyValue(SYSFILE_BLOB, Blobs.createBlob("cleanup blob"));
        file.create();
        committedDocuments.add(file.getRef());
        committedDocuments.add(file.checkIn());
        for (int i = 0; i < 205; i++) {
            var placeless = session.createDocumentModel(null, "placeless-" + i, SYS_FILE);
            placeless.create();
            committedDocuments.add(placeless.getRef());
        }
        var relation = session.createDocumentModel(null, "placeless-relation", "SysRelation");
        relation.create();
        committedDocuments.add(relation.getRef());
        ACL changed = originalRootAcl.clone();
        changed.add(ACE.builder().user("cleanup-reader").permission("Read").build());
        session.getRootDocument().setACL(changed, true);
        session.save();
        nextTransaction();
        committedDocuments.forEach(ref -> assertTrue(session.exists(ref)));
        blobPath = ((Blob) session.getDocument(file.getRef()).getPropertyValue(SYSFILE_BLOB)).getFile().toPath();
        assertTrue(Files.exists(blobPath));
        originalStore = keyValues.getKeyValueStore("cleanup-dynamic-store");
        originalStore.put("cleanup-key", "value");
        taskId = tasks.submitTask(new ScrollerTask.Builder(BATCH_SET_PROPERTIES_TASK_NAME,
                "SELECT * FROM SysFile", session.getRepositoryName(), ADMIN_USER)
                .withTimestamp(null).param("sys_title", "cleanup").build());
        awaitTasks();
        assertEquals(COMPLETED, tasks.getStatus(taskId).getState());
    }

    @Test
    @Order(2)
    void reuseContextWithEmptyRepositoryAndRestoredRootPermissions() {
        assertSame(originalContext, context);
        committedDocuments.forEach(ref -> assertFalse(session.exists(ref), ref.toString()));
        assertEquals(originalRootAcl, session.getRootDocument().getLocalACL());
        assertEquals(0, session.query("SELECT * FROM SysContent, SysRelation").size());
        assertSame(originalStore, keyValues.getKeyValueStore("cleanup-dynamic-store"));
        assertNull(originalStore.getString("cleanup-key"));
        assertEquals(UNKNOWN, tasks.getStatus(taskId).getState());
        assertFalse(Files.exists(blobPath));
        originalStore.put("next", "usable");
        assertEquals("usable", originalStore.getString("next"));
    }
}
