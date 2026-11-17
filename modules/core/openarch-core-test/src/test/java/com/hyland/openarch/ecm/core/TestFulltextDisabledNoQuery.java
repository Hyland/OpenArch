/*
 * (C) Copyright 2020-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_FULLTEXT_BINARY;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.event.config.EventExecutionProperties;
import com.hyland.openarch.ecm.core.query.QueryParseException;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;

@ContextConfiguration(classes = FulltextModelTestConfiguration.class)
@TestPropertySource(properties = { "test.repository.fulltext.enabled=false",
        "com.hyland.openarch.ecm.core.event.tx.PostCommitExecutor.timeoutMs=42" })
public class TestFulltextDisabledNoQuery extends SpringRepositoryTest {

    @Autowired
    EventExecutionProperties eventPolicy;

    @Test
    void testBinaryText() {
        assertEquals(42, eventPolicy.tx().postCommitExecutor().timeoutMs());
        var doc = session.createDocumentModel("/", "doc", "FileFullText");
        doc.setPropertyValue(SYSFILE_BLOB, Blobs.createBlob("hello world"));
        doc.create();
        session.save();
        nextTransaction();
        doc.refresh();
        assertNull(doc.getPropertyValue(SYS_FULLTEXT_BINARY));
        var error = assertThrows(QueryParseException.class,
                () -> session.query("SELECT * FROM SysContent WHERE sys_fulltext = 'hello'"));
        assertTrue(error.getMessage().contains("Fulltext search not available"), error.getMessage());
    }
}
