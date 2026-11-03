/*
 * (C) Copyright 2025-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.rest.embedding;

import static jakarta.ws.rs.core.Response.Status.BAD_REQUEST;
import static jakarta.ws.rs.core.Response.Status.NOT_FOUND;
import static jakarta.ws.rs.core.Response.Status.OK;
import static jakarta.ws.rs.core.Response.Status.UNAUTHORIZED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_EMBEDDINGS;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;
import static com.hyland.openarch.rest.embedding.EmbeddingAPI.PATH;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static com.hyland.openarch.rest.utils.Headers.HXCS_REPOSITORY;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.hyland.openarch.ecm.core.SysEmbeddingsPolicies;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.impl.blob.FileBlob;
import com.hyland.openarch.ecm.core.schema.MixinNames;
import com.hyland.openarch.ecm.core.schema.TypeConstants;
import com.hyland.openarch.opensearch.test.util.ParquetBlobGenerator;
import com.hyland.openarch.rest.query.test.NativeQueryAPITest;
import com.hyland.openarch.rest.query.test.NativeQueryAPITestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.HttpMethod;
import jakarta.ws.rs.core.Response.Status;

@Tag("useOpenSearch")
@Import({ EmbeddingAPI.class, EmbeddingManager.class,
        NativeQueryAPITestConfiguration.EmbeddingsConfiguration.class })
public class EmbeddingAPITest extends NativeQueryAPITest {

    @TempDir
    Path temporaryDirectory;

    private DocumentModel document;

    private String embeddingId;

    @BeforeEach
    public void setup() throws Exception {
        document = createDocument();
        embeddingId = createEmbedding(document.getId());
    }

    @Test
    @WithAnonymousUser
    public void testGetEmbeddingByIdUnauthorized() throws Exception {
        checkResponse(UNAUTHORIZED, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), embeddingId));
    }

    @Test
    public void testGetEmbeddingById() throws Exception {
        checkResponse(OK, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), embeddingId));
    }

    @Test
    @WithMockUser(username = "ced9ee59-c4d5-4b58-866a-b84cd6cc6fae")
    public void testGetEmbeddingByIdWithAltUser() throws Exception {
        checkResponse(NOT_FOUND, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), embeddingId));
    }

    @Test
    public void testGetEmbeddingWhenDocumentNotFound() throws Exception {
        checkResponse(NOT_FOUND, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted("made-up-doc-id", embeddingId));
    }

    @Test
    public void testEmbeddingNotFound() throws Exception {
        checkResponse(NOT_FOUND, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), "made-up-id"));
    }

    @Test
    public void testCannotGetEmbeddingWithInvalidId() throws Exception {
        checkResponse(NOT_FOUND, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), ""));
        checkResponse(NOT_FOUND, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), " "));
        checkResponse(NOT_FOUND, GET, REPO_ID, PATH + "/%s/embedding/%s".formatted(document.getId(), "made-up-id"));
        checkResponse(BAD_REQUEST, GET, REPO_ID,
                PATH + "/%s/embedding/%s".formatted(document.getId(), "../some/made/up/path"));
    }

    private DocumentModel createDocument() throws Exception {
        DocumentModel document = session.createDocumentModel("/", "document", SYS_FILE);
        document.create();
        session.save();
        commitAndWaitForIndexing();
        return document;
    }

    private String createEmbedding(String docId) throws Exception {
        DocumentModel document = session.getDocument(new IdRef(docId));
        String embeddingId = UUID.randomUUID().toString();
        document.addMixin(MixinNames.SYS_HAS_EMBEDDINGS);

        // Generate test parquet blob with 1 embedding
        ParquetBlobGenerator parquetBlobGenerator = new ParquetBlobGenerator() {
            @Override
            protected Blob newParquetBlob() throws IOException {
                return new FileBlob(Files.createTempFile(temporaryDirectory, "embedding-", PARQUET_FILE_EXTENSION)
                        .toFile(), PARQUET_FILE_MIME_TYPE);
            }
        };
        Blob embeddingsBlob = parquetBlobGenerator.generateOneEmbedding(embeddingId, "test_type", true);

        // Create a single embeddings document with the generated blob
        String name = SysEmbeddingsPolicies.ensureEmbeddingsNamePrefix("child_1");
        DocumentModel embeddingDoc = session.createDocumentModel(document.getPathAsString(), name,
                TypeConstants.SYS_EMBEDDINGS);
        embeddingDoc.setPropertyValue(SYSEMB_EMBEDDINGS, embeddingsBlob);
        embeddingDoc.create();

        session.save();

        commitAndWaitForIndexing();
        return embeddingId;
    }

    private void checkResponse(Status expectedStatus, HttpMethod method, String repository, String path) throws Exception {
        mvc.perform(request(method, path).header(HXCS_REPOSITORY, repository))
                .andExpect(status().is(expectedStatus.getStatusCode()));
    }
}
