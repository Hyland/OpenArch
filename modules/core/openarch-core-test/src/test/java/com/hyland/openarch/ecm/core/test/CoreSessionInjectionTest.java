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

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_FULLTEXT_JOB_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.FulltextModelTestConfiguration;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.event.config.EventExecutionProperties;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepository;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

@ContextConfiguration(classes = FulltextModelTestConfiguration.class)
public class CoreSessionInjectionTest extends SpringRepositoryTest {

    @Autowired
    EventExecutionProperties eventPolicy;

    @Test
    public void iCanAccessTheSession() throws Exception {
        assertNotNull(session);
    }

    @Test
    void repositoryDefaultsKeepFulltextAndLongPostCommitWaitingEnabled() {
        assertFalse(assertInstanceOf(DBSRepository.class, repositoryService.getRepository("test")).isFulltextDisabled());
        assertEquals(60000, eventPolicy.tx().postCommitExecutor().timeoutMs());
    }

    @Test
    void savingABlobMarksItForFulltextByDefault() {
        try {
            var document = session.createDocumentModel("/", "fulltext", "FileFullText");
            document.setPropertyValue(SYSFILE_BLOB, Blobs.createBlob("fulltext content"));
            document.create();
            session.save();
            document.refresh();
            assertEquals(document.getId(), document.getPropertyValue(SYS_FULLTEXT_JOB_ID));
        } finally {
            // This core fixture checks scheduling; extraction belongs to the enterprise fulltext processor.
            TransactionHelper.setTransactionRollbackOnly();
        }
    }

    @Nested
    @TestPropertySource(properties = "com.hyland.openarch.ecm.core.event.tx.post-commit-executor.timeout-ms=43")
    class ExplicitPostCommitTimeout {

        @Autowired
        EventExecutionProperties overriddenPolicy;

        @Test
        void canonicalSpringPropertyOverridesTheHarnessDefault() {
            assertEquals(43, overriddenPolicy.tx().postCommitExecutor().timeoutMs());
        }
    }

}
