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

import java.util.Set;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import com.hyland.openarch.async.tasks.TaskProcessorConfiguration;
import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.config.DefaultTaskProcessorsAutoConfiguration;
import com.hyland.openarch.async.tasks.message.BatchTask;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.listener.OpenSearchInlineListener;
import com.hyland.openarch.opensearch.tasks.IndexingBatchTaskProcessor;
import com.hyland.openarch.opensearch.tasks.IndexingScrollerTaskProcessor;
import com.hyland.openarch.opensearch.tasks.IndexingTaskProcessor;
import com.hyland.openarch.opensearch.tasks.message.IndexingTask;

/** Native equivalents of the indexing worker and inline document-listener contributions. */
@AutoConfiguration
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "native", matchIfMissing = true)
@ImportAutoConfiguration(DefaultTaskProcessorsAutoConfiguration.class)
public class NativeSearchIndexingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(name = "indexing")
    TaskProcessorConfiguration<IndexingTask> indexing(ObjectProvider<OpenSearchService> search,
            ObjectProvider<TaskService> tasks, Environment environment) {
        return new TaskProcessorConfiguration<>(new IndexingTaskProcessor(search::getObject, tasks::getObject,
                environment::getProperty));
    }

    @Bean
    @ConditionalOnMissingBean(name = "bucketIndexing")
    TaskProcessorConfiguration<BatchTask> bucketIndexing(TaskProcessorServices services,
            ObjectProvider<OpenSearchService> search) {
        return new TaskProcessorConfiguration<>(new IndexingBatchTaskProcessor(services, search::getObject));
    }

    @Bean
    @ConditionalOnMissingBean(name = "scrollerIndexing")
    TaskProcessorConfiguration<ScrollerTask> scrollerIndexing(TaskProcessorServices services) {
        return new TaskProcessorConfiguration<>(new IndexingScrollerTaskProcessor(services));
    }

    @Bean
    @ConditionalOnMissingBean(OpenSearchInlineListener.class)
    OpenSearchInlineListener openSearchInlineListener(ObjectProvider<OpenSearchService> search, CoreSessionAccess sessions) {
        return new OpenSearchInlineListener(search::getObject, sessions);
    }

    @Bean
    @ConditionalOnMissingBean(name = "openSearchInlineListenerDescriptor")
    EventListenerDescriptor openSearchInlineListenerDescriptor(OpenSearchInlineListener listener) {
        return new EventListenerDescriptor("openSearchInlineListener", 500,
                Set.of("documentModified", "documentCreated", "documentCreatedByCopy", "documentMoved",
                        "documentRestored", "documentSecurityUpdated", "documentRemoved", "aboutToCheckIn",
                        "documentCheckedOut", "documentCheckedIn", "binaryTextUpdated", "childrenOrderChanged",
                        "documentTrashed", "documentUntrashed", "afterMakeRecord", "afterSetRetention",
                        "afterExtendRetention", "afterSetLegalHold", "afterRemoveLegalHold"), listener);
    }
}
