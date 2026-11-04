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
package com.hyland.openarch.rest.upload.test;

import static com.hyland.openarch.rest.upload.UploadAPI.PATH;
import static com.hyland.openarch.rest.upload.UploadExternalUriClient.UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY;
import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static org.springframework.http.HttpMethod.POST;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import com.hyland.openarch.rest.document.test.ContentTestHelper;
import com.hyland.openarch.rest.document.test.NativeAPITest;
import com.hyland.openarch.rest.upload.UploadAPI;
import com.hyland.openarch.rest.utils.Versions;

class UploadUriPolicyAPITest {

    @Import({ UploadAPI.class, NativeUploadTestConfiguration.class })
    abstract static class PolicyContext extends NativeAPITest {
        void assertRejected() throws Exception {
            String uri = "https://www.example.com/images/earth/earth-night.jpeg";
            var headers = getBaseHeaders();
            headers.set("Accept", Versions.APP_HXCS_JSON_V1);
            headers.set("Content-Type", "text/uri-list");
            var result = checkResponseWithPayload(BAD_REQUEST, POST, headers, uri,
                    PATH + "?fileName={fileName}", "earth-night.jpeg");
            ContentTestHelper.checkErrorResponse(BAD_REQUEST, "Invalid URI " + uri, result);
        }
    }

    @Nested
    @TestPropertySource(properties = UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY + "=")
    class EmptyAllowedHosts extends PolicyContext {
        @Test
        void testUploadReturnsBadRequestWithEmptyUriAllowedHostList() throws Exception {
            assertRejected();
        }
    }

    @Nested
    @TestPropertySource(properties = UPLOAD_URI_ALLOWED_HOST_LIST_PROPERTY + "=google.com")
    class DifferentAllowedHost extends PolicyContext {
        @Test
        void testUploadReturnsBadRequestWhenUriHostNameNotInAllowedHostList() throws Exception {
            assertRejected();
        }
    }
}
