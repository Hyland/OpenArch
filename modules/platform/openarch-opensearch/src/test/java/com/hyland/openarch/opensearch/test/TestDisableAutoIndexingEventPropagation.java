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
package com.hyland.openarch.opensearch.test;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.opensearch.OpenSearchConstants.DISABLE_AUTO_INDEXING;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.ecm.core.test.NativeRepositoryTestConfiguration;
import com.hyland.openarch.opensearch.NativeSearchIndexingAutoConfiguration;
import com.hyland.openarch.opensearch.api.OpenSearchService;
import com.hyland.openarch.opensearch.commands.IndexingCommand;
import com.hyland.openarch.runtime.jtajca.config.ImperativeTransactionAutoConfiguration;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class TestDisableAutoIndexingEventPropagation {

    @Test
    void earlierListenerCanDisableAutomaticIndexingThroughSharedEventContext() {
        var search = mock(OpenSearchService.class);
        var disableIndexer = new EventListenerDescriptor("disableAutoIndexing", 100, Set.of("documentCreated"),
                event -> {
                    if (event.getContext() instanceof DocumentEventContext docContext
                            && "skip-indexing".equals(docContext.getSourceDocument().getPropertyValue(SYS_TITLE))) {
                        event.getContext().setProperty(DISABLE_AUTO_INDEXING, true);
                    }
                });
        new ApplicationContextRunner()
                    .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                    .withUserConfiguration(ImperativeTransactionAutoConfiguration.class,
                    NativeRepositoryTestConfiguration.class)
                    .withPropertyValues("nuxeo.test.core=mem")
                    .withConfiguration(AutoConfigurations.of(NativeSearchIndexingAutoConfiguration.class))
                    .withBean(OpenSearchService.class, () -> search)
                    .withBean("disableAutoIndexingListener", EventListenerDescriptor.class, () -> disableIndexer)
                    .run(context -> {
                        org.assertj.core.api.Assertions.assertThat(context).hasNotFailed();
                        TransactionHelper.runInTransaction(() -> {
                            var session = context.getBean(CoreSessionAccess.class).getSystemSession("test");
                            var skipped = session.createDocumentModel("/", "skipped", "SysFile");
                            skipped.setPropertyValue(SYS_TITLE, "skip-indexing");
                            skipped.create();
                            session.save();
                        });
                        verify(search, never()).runIndexingWorker(anyList());

                        var indexedId = new AtomicReference<String>();
                        TransactionHelper.runInTransaction(() -> {
                            var session = context.getBean(CoreSessionAccess.class).getSystemSession("test");
                            var indexed = session.createDocumentModel("/", "indexed", "SysFile");
                            indexed.setPropertyValue(SYS_TITLE, "indexed-title");
                            indexed.create();
                            indexedId.set(indexed.getId());
                            session.save();
                        });
                        ArgumentCaptor<java.util.List<IndexingCommand>> commands = ArgumentCaptor.captor();
                        verify(search).runIndexingWorker(commands.capture());
                        org.assertj.core.api.Assertions.assertThat(commands.getValue()).hasSize(1);
                        org.assertj.core.api.Assertions.assertThat(commands.getValue().getFirst().getTargetDocumentId())
                                .isEqualTo(indexedId.get());
                    });
    }
}
