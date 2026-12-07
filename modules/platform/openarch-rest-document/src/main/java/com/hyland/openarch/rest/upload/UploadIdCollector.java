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

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Collects the upload ids referenced anywhere in a document payload: blob properties ({@code {"uploadId": "..."}}),
 * at any depth, and JSON patch operations setting one ({@code {"path": ".../uploadId", "value": "..."}}).
 */
public final class UploadIdCollector {

    /** Key of the upload id in a blob property that references an upload. */
    public static final String UPLOAD_ID_MARKER = "uploadId";

    protected static final String PATCH_PATH = "path";

    protected static final String PATCH_VALUE = "value";

    private UploadIdCollector() {
        // utility class
    }

    public static Set<String> collect(Object value) {
        Set<String> uploadIds = new LinkedHashSet<>();
        collect(value, uploadIds);
        return uploadIds;
    }

    protected static void collect(Object value, Set<String> uploadIds) {
        if (value instanceof Map<?, ?> map) {
            if (map.get(UPLOAD_ID_MARKER) instanceof String uploadId) {
                uploadIds.add(uploadId);
            } else if (map.get(PATCH_PATH) instanceof String path && path.endsWith("/" + UPLOAD_ID_MARKER)
                    && map.get(PATCH_VALUE) instanceof String uploadId) {
                // JSON patch operation setting the upload id of a blob property, e.g. /sysfile_blob/uploadId
                uploadIds.add(uploadId);
            } else {
                map.values().forEach(v -> collect(v, uploadIds));
            }
        } else if (value instanceof Collection<?> collection) {
            collection.forEach(v -> collect(v, uploadIds));
        } else if (value instanceof Object[] array) {
            for (Object v : array) {
                collect(v, uploadIds);
            }
        }
    }

}
