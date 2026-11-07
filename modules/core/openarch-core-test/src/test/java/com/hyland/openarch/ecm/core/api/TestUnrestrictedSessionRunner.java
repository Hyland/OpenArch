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
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.security.ACL;
import com.hyland.openarch.ecm.core.api.security.SecurityConstants;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;

/**
 * Test unrestricted session runner.
 */
public class TestUnrestrictedSessionRunner extends SpringRepositoryTest {

    private static final String USERNAME = "bob";

    private static final String DOC_NAME = "doc";

    private static final String NEW_TITLE = "new title";

    @Test
    public void testUnrestrictedPropertySetter() throws Exception {
        CoreSession userSession = getCoreSession(USERNAME);
        DocumentRef ref = sessions.doPrivilegedResult(userSession, privileged -> {
            DocumentModel root = privileged.getRootDocument();
            ACL acl = root.getLocalACL();
            acl.add(ACE.builder().user(USERNAME).permission(SecurityConstants.READ_WRITE).build());
            root.setACL(acl, true);
            DocumentModel doc = privileged.createDocumentModel("/", DOC_NAME, SYS_FILE);
            doc.setPropertyValue(SYS_TITLE, NEW_TITLE);
            doc.create();
            return doc.getRef();
        });
        DocumentModel doc = userSession.getDocument(ref);
        assertEquals(NEW_TITLE, doc.getPropertyValue(SYS_TITLE));
    }

    @Test
    public void testUnrestrictedSessionSeesDocCreatedBefore() throws Exception {
        DocumentModel doc = session.createDocumentModel("/", DOC_NAME, SYS_FILE);
        doc.create();
        String name = sessions.doPrivilegedResult(session, privileged -> privileged.getDocument(doc.getRef()).getName());
        assertEquals(DOC_NAME, name);
    }
}
