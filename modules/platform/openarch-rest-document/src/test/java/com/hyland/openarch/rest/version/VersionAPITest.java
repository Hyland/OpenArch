/*
 * (C) Copyright 2025-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.version;

import static jakarta.ws.rs.core.Response.Status.NOT_FOUND;
import static jakarta.ws.rs.core.Response.Status.OK;
import static jakarta.ws.rs.core.Response.Status.PRECONDITION_FAILED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;
import static com.hyland.openarch.rest.document.AbstractDocumentAPI.PATH;
import static org.springframework.http.HttpMethod.POST;

import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentConstants;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.DocumentRef;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.rest.checkin.CheckInAPI;
import com.hyland.openarch.rest.document.test.NativeDocumentAPITest;
import org.springframework.context.annotation.Import;

@Import({ CheckInAPI.class, VersionAPI.class })
class VersionAPITest extends NativeDocumentAPITest {

    protected CoreSession coreSession;

    protected DocumentModel doc;

    protected DocumentModel anotherDoc;

    @BeforeEach
    public void setUp() {
        coreSession = session;
        doc = coreSession.createDocumentModel("/", "foo", "MyFile");
        doc.create();
        coreSession.save();
    }

    @AfterEach
    public void tearDown() {
        coreSession.removeDocument(doc.getRef());
        if (anotherDoc != null) {
            coreSession.removeDocument(anotherDoc.getRef());
        }
        coreSession.save();
    }

    @Test
    void shouldRestoreVersionSuccessfully() throws Exception {
        DocumentRef docRef = new IdRef(doc.getId());
        // create a version 1 with checkin
        DocumentRef versionRef = coreSession.checkIn(docRef);
        String versionId = coreSession.getDocument(versionRef).getId();
        // modify the working copy sys_title to "bar"
        doc.setPropertyValue("sys_title", "bar");
        coreSession.save();
        doc = coreSession.getDocument(doc.getRef());
        //checkin to the version 2
        coreSession.checkIn(docRef);
        coreSession.save();

        // restore to the version 1
        checkResponseWithPayload(OK, POST, REPO_ID, null, PATH + "/" + versionId + "/restore");

        // check that the title is foo again
        doc = coreSession.getDocument(doc.getRef());
        assertEquals("foo", doc.getPropertyValue("sys_title"));
        // the version of working copy is unchanged after restoring the version 1.0
        assertEquals(2L, doc.getVersion());
        assertEquals(0L, doc.getMinorVersion());
        assertFalse((Boolean) doc.getPropertyValue(DocumentConstants.SYSVER_IS_VERSION));
        assertNull(doc.getPropertyValue(DocumentConstants.SYSVER_CREATED));
        assertNull(doc.getPropertyValue(DocumentConstants.SYSVER_CREATOR));
        assertNull(doc.getPropertyValue(DocumentConstants.SYSVER_TITLE));
        assertNull(doc.getPropertyValue(DocumentConstants.SYSVER_DESCRIPTION));
    }

    @Test
    void shouldRestoreVersionReturn412WhenDocumentIsNotVersioniable() throws Exception {
        DocumentRef docRef = new IdRef(doc.getId());
        // create a version 1 with checkin
        DocumentRef versionRef = coreSession.checkIn(docRef);
        String versionId = coreSession.getDocument(versionRef).getId();
        doc = coreSession.getDocument(doc.getRef());
        doc.setPrimaryTypeAndMixinTypes(SYS_FILE, Set.of());
        coreSession.save();
        // when document is not versionable anymore, 412 should be returned
        checkResponseWithPayload(PRECONDITION_FAILED, POST, REPO_ID, null, PATH + "/" + versionId + "/restore");
    }

    @Test
    void shouldRestoreVersionReturn422WhenDocumentIsNotVersion() throws Exception {
        anotherDoc = coreSession.createDocumentModel("/", "Another File", "MyFile");
        anotherDoc.create();
        coreSession.save();
        checkResponseWithPayload(UNPROCESSABLE_ENTITY, POST, REPO_ID, null, PATH + "/" + anotherDoc.getId() + "/restore");
    }

    @Test
    void shouldRestoreVersionReturn404WhenDocumentDoesNotExist() throws Exception {
        checkResponseWithPayload(NOT_FOUND, POST, REPO_ID, null, PATH + "/notExistingDocument/restore");
    }
}
