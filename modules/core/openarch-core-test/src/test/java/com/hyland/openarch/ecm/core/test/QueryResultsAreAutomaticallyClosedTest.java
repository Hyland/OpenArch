/*
 * (C) Copyright 2012-2026 Hyland (https://www.hyland.com/).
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

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.IterableQueryResult;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

public class QueryResultsAreAutomaticallyClosedTest extends SpringRepositoryTest {

    @BeforeEach
    void initializeRepository() {
        new DefaultRepositoryInit().populate(session);
        session.save();
        nextTransaction();
    }

    // needs a JCA connection for this to work
    @Test
    public void testTransactional() {
        CoreSession session = sessions.getSystemSession("test");
        try (IterableQueryResult results = session.queryAndFetch("SELECT * FROM SysContent")) {
            TransactionHelper.commitOrRollbackTransaction();
            TransactionHelper.startTransaction();
            assertFalse(results.mustBeClosed());
        }
    }

    @SuppressWarnings("resource") // we specifically test indirect close
    @Test
    public void testNested() {
        IterableQueryResult mainResults;
        CoreSession main = sessions.getSystemSession("test");
        AtomicReference<IterableQueryResult> nested = new AtomicReference<>();
        mainResults = main.queryAndFetch("SELECT * FROM SysContent");
        sessions.doPrivileged("test", privileged -> nested.set(privileged.queryAndFetch("SELECT * FROM SysContent")));
        TransactionHelper.commitOrRollbackTransaction();
        TransactionHelper.startTransaction();
        assertFalse(mainResults.mustBeClosed());
        assertFalse(nested.get().mustBeClosed());
    }
}
