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
package com.hyland.openarch.rest.document.test;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSGOV_RETAIN_UNTIL;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSVER_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_MODIFIED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_DESCRIPTION;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_LIFECYCLE_STATE;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_LOCK_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_VERSION;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FOLDER;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.skyscreamer.jsonassert.JSONCompareMode.STRICT;

import java.time.Duration;
import java.util.function.UnaryOperator;

import org.skyscreamer.jsonassert.Customization;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.ValueMatcher;
import org.skyscreamer.jsonassert.comparator.CustomComparator;
import org.skyscreamer.jsonassert.comparator.JSONComparator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.security.ACE;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.rest.document.DocumentMapper;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

import tools.jackson.databind.ObjectMapper;

@Import({ DocumentMapperTest.MapperConfiguration.class, NativeDocumentAPITest.VersionableModel.class })
public abstract class NativeDocumentDTOWriteTest extends SpringRepositoryTest {

    protected static final String MY_FILE = "MyFile";

    protected static final String MY_GOVERNABLE_FILE = "MyGovernableFile";

    private static final ValueMatcher<Object> NON_NULL_MATCHER = ContentTestHelper.NON_NULL_MATCHER;

    private static final JSONComparator DOC_COMPARATOR = new CustomComparator(STRICT,
            new Customization(SYS_CREATED, NON_NULL_MATCHER), new Customization(SYS_MODIFIED, NON_NULL_MATCHER),
            new Customization(SYSVER_CREATED, NON_NULL_MATCHER), new Customization(SYS_LOCK_CREATED, NON_NULL_MATCHER),
            new Customization(SYSGOV_RETAIN_UNTIL, NON_NULL_MATCHER));

    @Autowired
    protected ObjectMapper mapper;

    @Autowired
    protected DocumentMapper documentMapper;

    protected void setLifecycleState(DocumentModel doc, String state) {
        doc.setPropertyValue(SYS_LIFECYCLE_STATE, state);
    }

    protected void doTestWrite(String type, boolean withEmptyLists, UnaryOperator<DocumentModel> func, String expected)
            throws Exception {
        var foo = session.createDocumentModel("/", "foo", SYS_FOLDER);
        foo.create();
        var bar = session.createDocumentModel("/foo", "bar", SYS_FOLDER);
        var acl = bar.getLocalACL();
        acl.add(ACE.builder().user("aliceId").permission(READ_VERSION).build());
        bar.setACL(acl, true);
        bar.create();
        var doc = session.createDocumentModel("/foo/bar", "file", type);
        doc.setPropertyValue(SYS_TITLE, "Some file");
        doc.setPropertyValue(SYS_DESCRIPTION, "My description");
        doc.setPropertyValue(SYSFILE_BLOB, Blobs.createBlob("hello", "text/plain", "UTF-8", "hello.txt"));
        doc.create();
        acl = doc.getLocalACL();
        acl.add(ACE.builder().user("bobId").permission(READ).build());
        doc.setACL(acl, true);
        setLifecycleState(doc, "draft");
        doc.setLock();
        doc = func.apply(doc);
        session.save();
        TransactionHelper.commitOrRollbackTransaction();
        TransactionHelper.startTransaction();
        assertTrue(tasks.awaitCompletion(Duration.ofSeconds(20)));
        doc.refresh();
        String actual = mapper.writeValueAsString(documentMapper.documentModelToDocumentDTO(doc, withEmptyLists));
        expected = expected.replace("{DOCID}", doc.getId())
                .replace("{PARENTID}", doc.getParentRef().toString())
                .replace("{ANCESTORIDS}", String.join("\", \"", doc.getAncestorIds())).replace("{NAME}", doc.getName());
        JSONAssert.assertEquals(actual, expected, actual, DOC_COMPARATOR);
    }
}
