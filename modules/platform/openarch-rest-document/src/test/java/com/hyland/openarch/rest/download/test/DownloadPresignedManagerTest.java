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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

@Import(NativePresignedUrlTestConfiguration.class)
class DownloadPresignedManagerTest extends NativeDownloadManagerTest {

    @Test
    void testGeneratePresignedUrlWithoutFilename() throws IOException {
        var document = createDocument();
        session.save();
        var response = downloadManager.generatePresignedUrl(repoId, document.getId(), SYSFILE_BLOB, null, 5000L);
        assertEquals(HttpStatus.OK, response.getStatusCode());
    }

    @Test
    void testGeneratePresignedUrlOnGlobalExpiryPost() throws IOException {
        var document = createDocument();
        session.save();
        var response = downloadManager.generatePresignedUrl(repoId, document.getId(), SYSFILE_BLOB, FILENAME, 5000L);
        assertTrue(DownloadManagerTest.containsPreSignedURLWithExpiration(response.getBody(), 3600));
    }
}
