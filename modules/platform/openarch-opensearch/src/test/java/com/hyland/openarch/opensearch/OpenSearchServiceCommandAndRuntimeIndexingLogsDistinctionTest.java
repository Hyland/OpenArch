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
package com.hyland.openarch.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import jakarta.json.spi.JsonProvider;
import jakarta.json.stream.JsonGenerator;

import org.apache.hc.core5.http.HttpStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.TestPropertySource;
import org.opensearch.client.json.JsonpMapper;
import org.opensearch.client.opensearch._types.ErrorCause;
import org.opensearch.client.opensearch.core.BulkResponse;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;

import com.hyland.openarch.ecm.core.api.BulkIndexingException;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.ecm.core.test.SpringRepositoryTest;
import com.hyland.openarch.opensearch.api.OpenSearchClient;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.opensearch.config.OpenSearchIndexConfig;
import org.mockito.Mockito;

@Import({ OpenSearchServiceAutoConfiguration.class,
        OpenSearchServiceCommandAndRuntimeIndexingLogsDistinctionTest.SearchConfiguration.class })
@TestPropertySource(properties = "opensearch.addressList=${nuxeo.test.opensearch.addressList:http://localhost:9200}")
@ExtendWith(OutputCaptureExtension.class)
class OpenSearchServiceCommandAndRuntimeIndexingLogsDistinctionTest extends SpringRepositoryTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class SearchConfiguration {

        @Bean
        OpenSearchIndexConfig testSearchIndex() throws IOException {
            return new OpenSearchIndexConfig("test-search", "test", "doc", false, 1,
                    resource("test-settings.json"), resource("test-dynamic-settings.json"),
                    resource("test-mapping.json"), new String[] { "sys_*" }, new String[] { "sys_fulltextBinary" });
        }

        private static String resource(String name) throws IOException {
            return Objects.requireNonNull(new ClassPathResource(name).getContentAsString(StandardCharsets.UTF_8));
        }
    }

    @Autowired
    OpenSearchServiceImpl search;

    private OpenSearchClient originalClient;

    private final OpenSearchClient mockClient = mock(OpenSearchClient.class);

    @AfterEach
    void restoreOwnedClient() {
        if (originalClient != null) {
            search.setOpenSearchClient(originalClient);
        }
    }

    private void useMockClient() {
        originalClient = search.getClient();
        search.setOpenSearchClient(mockClient);
    }

    @Test
    void logsCommandReindexingFailure(CapturedOutput output) {
        DocumentModel doc = createDocument();
        useMockClient();
        when(mockClient.index(any())).thenThrow(new RepositoryException("test"));

        IndexingCommand command = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
        assertThrows(RepositoryException.class, () -> search.indexNonRecursive(command, true));

        assertThat(output.getAll()).contains("OpenSearchService indexing task failed. Re-Indexing Command");
    }

    @Test
    void logsRuntimeIndexingFailure(CapturedOutput output) {
        DocumentModel doc = createDocument();
        useMockClient();
        when(mockClient.index(any())).thenThrow(new RepositoryException("test"));

        IndexingCommand command = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
        assertThrows(RepositoryException.class, () -> search.indexNonRecursive(command, false));

        assertThat(output.getAll()).contains("OpenSearchService indexing task failed. Runtime Indexing");
    }

    @Test
    void logsCommandReindexingFailureWhenSendingBulkCommands(CapturedOutput output) {
        DocumentModel doc = createDocument();
        useMockClient();
        configureBulkError();

        IndexingCommand command = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
        assertThrows(BulkIndexingException.class,
                () -> search.indexNonRecursive(List.of(badCommand(doc), command), true));

        assertThat(output.getAll()).contains("OpenSearchService indexing task failed. Re-Indexing Command");
    }

    @Test
    void logsRuntimeIndexingFailureWhenSendingBulkCommands(CapturedOutput output) {
        DocumentModel doc = createDocument();
        useMockClient();
        configureBulkError();

        IndexingCommand command = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
        assertThrows(BulkIndexingException.class,
                () -> search.indexNonRecursive(List.of(badCommand(doc), command), false));

        assertThat(output.getAll()).contains("OpenSearchService indexing task failed. Runtime Indexing");
    }

    @Test
    void answersServiceUnavailableWhenBulkItemsAreRejectedWithATransientStatus() {
        DocumentModel doc = createDocument();
        useMockClient();
        configureBulkError(HttpStatus.SC_TOO_MANY_REQUESTS);

        IndexingCommand command = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
        List<IndexingCommand> commands = List.of(badCommand(doc), command);
        RepositoryException exception = assertThrows(RepositoryException.class,
                () -> search.indexNonRecursive(commands, false));

        assertEquals(HttpStatus.SC_SERVICE_UNAVAILABLE, exception.getStatusCode());
    }

    @Test
    void abortsWhenATransientBulkItemIsFollowedByAPermanentOne() {
        assertBulkItemStatusesAbortTheTask(HttpStatus.SC_TOO_MANY_REQUESTS, HttpStatus.SC_BAD_REQUEST);
    }

    @Test
    void abortsWhenAPermanentBulkItemIsFollowedByATransientOne() {
        assertBulkItemStatusesAbortTheTask(HttpStatus.SC_BAD_REQUEST, HttpStatus.SC_TOO_MANY_REQUESTS);
    }

    private void assertBulkItemStatusesAbortTheTask(int firstStatus, int secondStatus) {
        DocumentModel doc = createDocument();
        useMockClient();
        configureBulkError(firstStatus, secondStatus);

        IndexingCommand command = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
        List<IndexingCommand> commands = List.of(badCommand(doc), command);
        assertThrows(BulkIndexingException.class, () -> search.indexNonRecursive(commands, false));
    }

    private DocumentModel createDocument() {
        DocumentModel doc = session.createDocumentModel("/", "File1", "SysFile");
        doc.create();
        session.save();
        return doc;
    }

    private IndexingCommand badCommand(DocumentModel document) {
        IndexingCommand command = Mockito.mock(IndexingCommand.class);
        when(command.getRepositoryName()).thenReturn(document.getRepositoryName());
        when(command.getTargetDocumentId()).thenReturn(document.getId());
        return command;
    }

    private void configureBulkError() {
        configureBulkError(HttpStatus.SC_BAD_REQUEST);
    }

    /** A bulk response with one failed item per given status. */
    private void configureBulkError(int... statuses) {
        BulkResponse response = mock(BulkResponse.class);
        List<BulkResponseItem> items = new ArrayList<>();
        for (int status : statuses) {
            BulkResponseItem item = mock(BulkResponseItem.class);
            when(item.error()).thenReturn(mock(ErrorCause.class));
            when(item.status()).thenReturn(status);
            items.add(item);
        }
        JsonProvider jsonProvider = mock(JsonProvider.class);
        JsonpMapper mapper = mock(JsonpMapper.class);
        JsonGenerator generator = mock(JsonGenerator.class);

        when(mockClient.getJsonpMapper()).thenReturn(mapper);
        when(mapper.jsonProvider()).thenReturn(jsonProvider);
        when(jsonProvider.createGenerator(any(Writer.class))).thenReturn(generator);
        when(mockClient.bulk(any())).thenReturn(response);
        when(response.errors()).thenReturn(true);
        when(response.items()).thenReturn(items);
    }
}
