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
package com.hyland.openarch.rest.download.test;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static jakarta.ws.rs.core.Response.Status.OK;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.HttpMethod.GET;
import static com.hyland.openarch.rest.download.test.DownloadAPITest.containsPreSignedURLWithExpiration;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;

@Import(NativePresignedUrlTestConfiguration.class)
class DownloadPresignedAPITest extends NativeDownloadAPITest {

    @Test
    void testGetDownloadUrl() throws Exception {
        var result = checkResponseStatus(GET, OK, docId, SYSFILE_BLOB, GENERATE_URL_QUERY_PARAMS);
        assertTrue(containsPreSignedURLWithExpiration(result.andReturn().getResponse().getContentAsString(), 3600));
    }

    @Test
    void testGetDownloadUrlInline() throws Exception {
        setSysFileBlob("image/png", "picture.png", "not really a png");
        var result = checkResponseStatus(GET, OK, docId, SYSFILE_BLOB, Map.of("inline", "true"));
        assertTrue(result.andReturn().getResponse().getContentAsString().contains("inline=true"));
    }

    @Test
    void testGetDownloadUrlIsNotInlineForTextWithoutNoSniff() throws Exception {
        var result = checkResponseStatus(GET, OK, docId, SYSFILE_BLOB, Map.of("inline", "true"));
        assertTrue(result.andReturn().getResponse().getContentAsString().contains("inline=false"));
    }

    @Test
    void testGetDownloadUrlDefaultsToNotInline() throws Exception {
        var result = checkResponseStatus(GET, OK, docId, SYSFILE_BLOB, GENERATE_URL_QUERY_PARAMS);
        assertTrue(result.andReturn().getResponse().getContentAsString().contains("inline=false"));
    }

    @Test
    void testGetDownloadUrlComplexBlob() throws Exception {
        var result = checkResponseStatus(GET, OK, docId, "tp_fileComplexList/0/blobItem", GENERATE_URL_QUERY_PARAMS);
        assertTrue(containsPreSignedURLWithExpiration(result.andReturn().getResponse().getContentAsString(), 3600));
    }

    @Test
    void testPresignedUrlIsNotInlineForExecutableContentType() throws Exception {
        setSysFileBlob("text/html", "evil.html", "<script>alert(1)</script>");
        var result = checkResponseStatus(GET, OK, docId, SYSFILE_BLOB, Map.of("inline", "true"));
        assertTrue(result.andReturn().getResponse().getContentAsString().contains("inline=false"));
    }
}
