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
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;

public final class RestTestDocuments {

    private RestTestDocuments() {
    }

    public static Blob blob(String name, String content) {
        Blob blob = Blobs.createBlob(content);
        blob.setFilename(name);
        return blob;
    }

    public static DocumentModel singleDocument(CoreSession session) {
        DocumentModel doc = session.createDocumentModel("/", "doc", "TestDocument");
        doc.setPropertyValue(SYS_TITLE, "title");
        doc.setPropertyValue("tp_decimal", new BigDecimal("1234567890.12345678901234567890"));
        doc.setPropertyValue("tp_stringArray", new String[] { "foo", "bar" });
        Instant cal = Instant.parse("2013-02-28T13:24:56Z");
        doc.setPropertyValue("tp_dateArray", new Object[] { cal });
        doc.setPropertyValue("tp_intArray", new Long[] { 1L, 2L, 3L });
        Map<String, Object> mapItem = Map.of("stringItem", "test1", "dateItem", cal, "intItem", 3L);
        doc.setPropertyValue("tp_complex", mapItem);
        doc.setPropertyValue("tp_complexChain", Map.of("chainStringItem", "test chain", "complexItem", mapItem));
        doc.setPropertyValue("tp_complexList", List.of(mapItem,
                Map.of("stringItem", "test2", "dateItem", cal, "intItem", 5L)));
        doc.setPropertyValue("tp_listOfLists",
                List.of(Map.of("stringItem", "foo", "stringListItem", List.of("a", "b"))));
        doc.setPropertyValue(SYSFILE_BLOB, blob("hello", "hello world!"));
        doc.setPropertyValue("tp_fileList",
                List.of(blob("foo", "hello multiple world1!"), blob("bar", "hello multiple world2!")));
        doc.setPropertyValue("tp_fileComplexList",
                List.of(Map.of("filenameItem", "bar", "blobItem", blob("complex", "hello complex world!"))));
        doc.create();
        session.save();
        return doc;
    }
}
