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
package com.hyland.openarch.rest.upload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class UploadIdCollectorTest {

    @Test
    void testCollectsNestedUploadIds() {
        Map<String, Object> properties = Map.of( //
                "sys_title", "title", //
                "sysfile_blob", Map.of("uploadId", "u1"), //
                "complex", Map.of("file", Map.of("uploadId", "u2", "filename", "renamed.txt")), //
                "files", List.of(Map.of("uploadId", "u3"), Map.of("blobKey", "k1")), //
                "array", new Object[] { Map.of("uploadId", "u4") });

        assertEquals(Set.of("u1", "u2", "u3", "u4"), UploadIdCollector.collect(properties));
    }

    @Test
    void testCollectsFromJsonPatch() {
        List<Object> patch = List.of(
                Map.of("op", "replace", "path", "/sysfile_blob", "value", Map.of("uploadId", "u1")));

        assertEquals(Set.of("u1"), UploadIdCollector.collect(patch));
    }

    @Test
    void testCollectsFromJsonPatchSettingTheUploadId() {
        List<Object> patch = List.of(Map.of("op", "add", "path", "/sysfile_blob/uploadId", "value", "u1"),
                Map.of("op", "replace", "path", "/sys_title", "value", "u2"));

        assertEquals(Set.of("u1"), UploadIdCollector.collect(patch));
    }

    @Test
    void testNoUploads() {
        assertTrue(UploadIdCollector.collect(Map.of("sys_title", "title")).isEmpty());
        assertTrue(UploadIdCollector.collect(null).isEmpty());
    }

}
