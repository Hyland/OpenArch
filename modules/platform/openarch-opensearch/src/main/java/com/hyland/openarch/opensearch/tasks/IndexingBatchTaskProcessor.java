/*
 * (C) Copyright 2023-2026 Hyland (https://www.hyland.com/).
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
package com.hyland.openarch.opensearch.tasks;

import static com.hyland.openarch.opensearch.OpenSearchServiceImpl.PROPERTY_REINDEXING_COMMAND;
import static com.hyland.openarch.opensearch.tasks.IndexingScrollerTaskProcessor.PROPERTY_SYNC_ALIAS;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.opensearch.Timestamp;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hyland.openarch.async.tasks.executors.AbstractBatchTaskProcessor;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.executors.BatchTaskExecution;

public class IndexingBatchTaskProcessor extends AbstractBatchTaskProcessor {

    public static final String BATCH_INDEXING_TASK_NAME = "bucketIndexing";

    private static final Logger log = LoggerFactory.getLogger(IndexingBatchTaskProcessor.class);

    private final Supplier<OpenSearchService> search;

    protected IndexingBatchTaskProcessor(BatchTaskExecution execution, Supplier<OpenSearchService> search) {
        super(execution);
        this.search = Objects.requireNonNull(search);
    }

    public IndexingBatchTaskProcessor(TaskProcessorServices services, Supplier<OpenSearchService> search) {
        super(services);
        this.search = Objects.requireNonNull(search);
    }

    @Override
    public String getName() {
        return BATCH_INDEXING_TASK_NAME;
    }

    @Override
    public void process(BatchTask task, List<String> documentIds, CoreSession session) {
        var oss = search.get();
        log.debug("Start index non recursive for task {}", task.getTaskId());
        var commandReindexing = (Boolean) task.getProperties().getOrDefault(PROPERTY_REINDEXING_COMMAND, false);
        oss.indexNonRecursive(getIndexingCommands(session, documentIds), commandReindexing);
    }

    private List<IndexingCommand> getIndexingCommands(CoreSession session, List<String> ids) {
        List<IndexingCommand> ret = new ArrayList<>(ids.size());
        long now = Timestamp.currentTimeMicros();
        for (DocumentModel doc : loadDocuments(session, ids)) {
            IndexingCommand cmd = new IndexingCommand(doc, IndexingCommand.Type.INSERT, false, false);
            cmd.setOrder(now);
            ret.add(cmd);
        }
        return ret;
    }

    @Override
    public void handlePostProcessing(BatchTask task) {
        var oss = search.get();
        var syncAlias = (Boolean) task.getProperties().getOrDefault(PROPERTY_SYNC_ALIAS, false);
        if (syncAlias) {
            log.debug("Sync alias for task {}", task.getTaskId());
            oss.syncSearchAndWriteAlias(oss.getIndexNameForRepository(task.getRepository()));
        }
    }

}
