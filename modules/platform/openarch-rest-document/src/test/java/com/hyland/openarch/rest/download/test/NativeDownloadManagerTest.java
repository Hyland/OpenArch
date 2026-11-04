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
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.Blobs;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTest;
import com.hyland.openarch.rest.download.DownloadManager;
import com.hyland.openarch.runtime.api.login.LoginService;

public abstract class NativeDownloadManagerTest extends NativeRepositoryTest {

    protected static final String CONTENT = "Hello World";

    protected static final String FILENAME = "myFile.txt";

    @Autowired
    protected LoginService loginService;

    @Autowired
    private ObjectProvider<CoreSessionAccess> sessionAccess;

    @Autowired
    private ObjectProvider<BlobService> blobs;

    @Autowired
    protected ObjectProvider<EventService> events;

    @Autowired
    private ObjectProvider<TypeService> types;

    @Value("${nuxeo.tmp.dir}")
    private Path temporaryDirectory;

    private final List<DownloadManager> managers = new ArrayList<>();

    protected String repoId;

    protected DownloadManager downloadManager;

    protected MockHttpServletRequest request;

    @BeforeEach
    void setUpDownloadManager() {
        repoId = session.getRepositoryName();
        request = new MockHttpServletRequest();
        downloadManager = newDownloadManager();
    }

    protected DownloadManager newDownloadManager() {
        var manager = new DownloadManager(request, sessionAccess, blobs, events, types, temporaryDirectory,
                new MockEnvironment().withProperty("openarch.runtime.mode", "native"));
        managers.add(manager);
        return manager;
    }

    @AfterEach
    void closeDownloadManagers() throws IOException {
        for (var manager : managers) {
            manager.closeTemporaryDownloads();
        }
    }

    protected DocumentModel createDocument() {
        return createDocument(createBlob(CONTENT, null, null, FILENAME, null));
    }

    protected Blob createBlob(String content, String mimeType, String encoding, String filename, String digest) {
        Blob blob = Blobs.createBlob(content);
        if (mimeType != null) {
            blob.setMimeType(mimeType);
        }
        if (encoding != null) {
            blob.setEncoding(encoding);
        }
        blob.setFilename(filename);
        if (digest != null) {
            blob.setDigest(digest);
        }
        return blob;
    }

    protected DocumentModel createDocument(Blob blob) {
        var document = session.createDocumentModel("/", "test", SYS_FILE);
        document.setPropertyValue(SYSFILE_BLOB, blob);
        document.create();
        session.save();
        document.refresh();
        return document;
    }
}
