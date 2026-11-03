/*
 * (C) Copyright 2015-2026 Hyland (https://www.hyland.com/).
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

package com.hyland.openarch.ecm.core.security;

import static java.time.temporal.ChronoUnit.DAYS;
import static java.time.temporal.ChronoUnit.SECONDS;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.hyland.openarch.ecm.core.test.NativeRepositoryTest.ADMIN_USER;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.api.local.DummyLoginFeature;
import com.hyland.openarch.ecm.core.api.security.ACL;
import jakarta.inject.Inject;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;


/**
 * @since 7.4
 */
public class TestACEStatusUpdate extends NativeRepositoryTest {

    @Inject
    protected RepositoryManager repositories;

    @Test
    public void shouldUpdateStatusToEffective() throws InterruptedException {
        DocumentModel doc = session.createDocumentModel("/", "folder", SYS_FOLDER);
        doc.create();

        Instant begin = Instant.now().plus(1, SECONDS);
        ACL acl = doc.getLocalACL();
        ACE ace = ACE.builder()
                     .user("leela")
                     .permission(READ)
                     .creator(ADMIN_USER)
                     .begin(begin)
                     .build();
        acl.add(ace);
        doc.setACL(acl, true);

        ACE leelaACE = getACEFor(acl, "leela");
        assertNotNull(leelaACE);
        assertTrue(leelaACE.isPending());

        // check that the ACE is pending
        doc = session.getDocument(doc.getRef());
        acl = doc.getLocalACL();
        leelaACE = getACEFor(acl, "leela");
        assertNotNull(leelaACE);
        assertTrue(leelaACE.isPending());

        // wait for the ACE to be effective
        runUpdateACEStatusScheduledJobAndWait(begin);

        doc = session.getDocument(doc.getRef());
        acl = doc.getLocalACL();
        leelaACE = getACEFor(acl, "leela");
        assertNotNull(leelaACE);
        assertTrue(leelaACE.isEffective());
    }

    protected ACE getACEFor(ACL acl, String username) {
        ACE foundACE = null;
        for (ACE ace : acl) {
            if ((ACE.USER_PREFIX + username).equals(ace.getPrincipal())) {
                foundACE = ace;
            }
        }
        return foundACE;
    }

    protected void runUpdateACEStatusScheduledJobAndWait(Instant boundary) {
        session.save();
        nextTransaction();
        await().atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(100))
                .until(() -> Instant.now().isAfter(boundary));
        new UpdateACEStatusScheduledJob(tasks, repositories).run();
        nextTransaction();
    }

    @Test
    public void shouldUpdateStatusToArchived() throws InterruptedException {
        DocumentModel doc = session.createDocumentModel("/", "folder", SYS_FOLDER);
        doc.create();

        Instant begin = Instant.now().minus(5, DAYS);
        Instant end = Instant.now().plus(1, SECONDS);
        ACL acl = doc.getLocalACL();
        ACE ace = ACE.builder()
                     .user("leela")
                     .permission(READ)
                     .creator(ADMIN_USER)
                     .begin(begin)
                     .end(end)
                     .build();
        acl.add(ace);
        doc.setACL(acl, true);

        ACE leelaACE = getACEFor(acl, "leela");
        assertNotNull(leelaACE);
        assertTrue(leelaACE.isEffective());

        // Before the ACE update, the ACE is still effective
        doc = session.getDocument(doc.getRef());
        acl = doc.getLocalACL();
        leelaACE = getACEFor(acl, "leela");
        assertNotNull(leelaACE);
        assertTrue(leelaACE.isEffective());

        // wait for the ACE to be effective
        runUpdateACEStatusScheduledJobAndWait(end);

        doc = session.getDocument(doc.getRef());
        acl = doc.getLocalACL();
        leelaACE = getACEFor(acl, "leela");
        assertNotNull(leelaACE);
        assertTrue(leelaACE.isArchived());
    }

    @Test
    public void shouldRemoveExpiredPrincipalFromReadACL() throws InterruptedException {
        DocumentModel doc = session.createDocumentModel("/", "folder", SYS_FOLDER);
        doc.create();

        Instant end = Instant.now().plus(1, SECONDS);
        ACL acl = doc.getLocalACL();
        acl.add(ACE.builder().user("leela").permission(READ).creator(TEST_ADMIN_USER).end(end).build());
        doc.setACL(acl, true);
        session.save();

        CoreSession leelaSession = CoreInstance.getCoreSession(session.getRepositoryName(),
                DummyLoginFeature.getTestPrincipal("leela", false));
        assertEquals(1, leelaSession.query("SELECT * FROM SysFolder").size());

        // let the ACE expire, then run the job
        await().atMost(Duration.ofSeconds(5L)).until(() -> Instant.now().isAfter(end));
        runUpdateACEStatusScheduledJobAndWait();

        assertEquals(0, leelaSession.query("SELECT * FROM SysFolder").size());
    }

    @Test
    public void shouldAddPrincipalToReadACLWhenACEBecomesEffective() throws InterruptedException {
        DocumentModel doc = session.createDocumentModel("/", "folder", SYS_FOLDER);
        doc.create();

        Instant begin = Instant.now().plus(1, SECONDS);
        ACL acl = doc.getLocalACL();
        acl.add(ACE.builder().user("leela").permission(READ).creator(TEST_ADMIN_USER).begin(begin).build());
        doc.setACL(acl, true);
        session.save();

        CoreSession leelaSession = CoreInstance.getCoreSession(session.getRepositoryName(),
                DummyLoginFeature.getTestPrincipal("leela", false));
        assertEquals(0, leelaSession.query("SELECT * FROM SysFolder").size());

        // let the ACE begin, then run the job
        await().atMost(Duration.ofSeconds(5L)).until(() -> Instant.now().isAfter(begin));
        runUpdateACEStatusScheduledJobAndWait();

        assertEquals(1, leelaSession.query("SELECT * FROM SysFolder").size());
    }
}
