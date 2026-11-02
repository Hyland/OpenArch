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
package com.hyland.openarch.ecm.core.storage.mem;

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_TITLE;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATOR;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_LAST_CONTRIBUTOR;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CONTRIBUTORS;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSFILE_BLOB;
import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_CREATED;
import static com.hyland.openarch.runtime.api.login.LoginService.SYSTEM_USERNAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import java.util.concurrent.atomic.AtomicReference;
import java.time.Duration;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import io.dropwizard.metrics5.SharedMetricRegistries;

import com.hyland.openarch.ecm.core.SessionImpl;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.async.tasks.TaskServiceImpl;
import com.hyland.openarch.async.tasks.TaskStatus;
import com.hyland.openarch.async.tasks.config.DefaultTaskProcessorsAutoConfiguration;
import com.hyland.openarch.async.tasks.config.TaskServiceAutoConfiguration;
import com.hyland.openarch.async.tasks.message.ScrollerTask;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.config.CoreTaskProcessorsAutoConfiguration;
import com.hyland.openarch.ecm.core.config.BlobStoreServicesAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.InMemoryBlobProvider;
import com.hyland.openarch.ecm.core.blob.LocalBlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.api.Blob;
import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.event.config.DocumentEventTasksAutoConfiguration;
import com.hyland.openarch.ecm.core.event.EventServiceImpl;
import com.hyland.openarch.ecm.core.event.PostCommitEventListener;
import com.hyland.openarch.ecm.core.event.impl.DocumentEventContext;
import com.hyland.openarch.ecm.core.event.impl.EventListenerDescriptor;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.config.NativeRepositoryTestConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryFactory;
import com.hyland.openarch.ecm.core.storage.dbs.DBSRepositoryServices;
import com.hyland.openarch.ecm.core.storage.dbs.DBSCachingRepository;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.jtajca.JtaActivator;
import com.hyland.openarch.runtime.jtajca.RepositoryContainer;
import com.hyland.openarch.runtime.transaction.TransactionHelper;

class NativeMemoryRepositoryIntegrationTest {

    private final JtaActivator transactions = new JtaActivator();

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(
            NativeRepositoryTestConfiguration.class, MemoryAssembly.class);

    @ParameterizedTest
    @ValueSource(strings = { "memory", "local" })
    void storesAndRollsBackRealBlobsWithoutRuntimeLookup(String backend, @TempDir Path temporary,
            @TempDir Path dataDirectory)
            throws Exception {
        try (var legacy = mockStatic(Framework.class)) {
            for (boolean transactional : new boolean[] { false, true }) {
                boolean[] cacheOptions = "local".equals(backend) ? new boolean[] { false }
                        : new boolean[] { false, true };
                for (boolean caching : cacheOptions) {
                    runner.withConfiguration(AutoConfigurations.of(BlobStoreServicesAutoConfiguration.class))
                            .withUserConfiguration(BlobAssembly.class)
                            .withPropertyValues("nuxeo.tmp.dir=" + temporary, "native.blob.backend=" + backend,
                                    "native.blob.data=" + dataDirectory,
                                    "native.blob.transactional=" + transactional, "native.blob.cache=" + caching)
                            .run(context -> {
                                assertThat(context).hasNotFailed();
                                var session = context.getBean(CoreSessionService.class)
                                        .createCoreSession(null, new SystemPrincipal());
                                var id = new AtomicReference<String>();
                                TransactionHelper.runInTransaction(() -> {
                                    var document = session.createDocumentModel("/", "file", "SysFile");
                                    document.create();
                                    document.setPropertyValue(SYSFILE_BLOB, new StringBlob("committed blob"));
                                    session.save();
                                    id.set(document.getId());
                                });
                                var ref = new IdRef(id.get());
                                TransactionHelper.startTransaction();
                                try {
                                    var document = session.getDocument(ref);
                                    document.setPropertyValue(SYSFILE_BLOB, new StringBlob("rolled back blob"));
                                    session.save();
                                } finally {
                                    TransactionHelper.setTransactionRollbackOnly();
                                    TransactionHelper.commitOrRollbackTransaction();
                                }
                                TransactionHelper.runInTransaction(() -> {
                                    Blob blob = (Blob) session.getDocument(ref).getPropertyValue(SYSFILE_BLOB);
                                    try {
                                        assertThat(blob.getString()).isEqualTo("committed blob");
                                    } catch (IOException e) {
                                        throw new AssertionError(e);
                                    }
                                });
                            });
                    try (var files = Files.list(temporary)) {
                        assertThat(files).isEmpty();
                    }
                }
            }
            legacy.verifyNoInteractions();
        }
    }

    @BeforeEach
    void startExistingImperativeTransactionFacility() {
        assertThat(Framework.isInitialized()).isFalse();
        // Keep the existing manager/helper; only replace its legacy deployment-property source.
        try (var legacyProperties = mockStatic(Framework.class)) {
            legacyProperties.when(() -> Framework.getProperty(RepositoryContainer.TX_TIMEOUT_PROPERTY,
                    RepositoryContainer.TX_TIMEOUT_PROPERTY_DEFAULT)).thenReturn("300");
            transactions.activate();
        }
    }

    @AfterEach
    void stopTransactionFacility() {
        TransactionHelper.commitOrRollbackTransaction();
        transactions.deactivate();
    }

    @Test
    void defaultMetadataRetainsActingUsersAndRollsBackContributorChangesWithTheDocument() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.run(context -> {
                assertThat(context).hasNotFailed();
                var sessions = context.getBean(CoreSessionService.class);
                var creator = sessions.createCoreSession(null, new SystemPrincipal("first-actor"));
                var updater = sessions.createCoreSession(null, new SystemPrincipal("second-actor"));
                var rollback = sessions.createCoreSession(null, new SystemPrincipal("rollback-actor"));
                var id = new AtomicReference<String>();
                TransactionHelper.runInTransaction(() -> {
                    var document = creator.createDocumentModel("/", "metadata", "SysFolder");
                    document.create();
                    creator.save();
                    id.set(document.getId());
                });
                var reference = new IdRef(id.get());
                TransactionHelper.runInTransaction(() -> {
                    updater.getDocument(reference).setPropertyValue(SYS_TITLE, "committed");
                    updater.save();
                });
                TransactionHelper.startTransaction();
                try {
                    rollback.getDocument(reference).setPropertyValue(SYS_TITLE, "rolled back");
                    rollback.save();
                } finally {
                    TransactionHelper.setTransactionRollbackOnly();
                    TransactionHelper.commitOrRollbackTransaction();
                }
                TransactionHelper.runInTransaction(() -> {
                    var document = creator.getDocument(reference);
                    assertThat(document.getPropertyValue(SYS_CREATED)).isNotNull();
                    assertThat(document.getPropertyValue(SYS_CREATOR)).isEqualTo("first-actor");
                    assertThat(document.getPropertyValue(SYS_LAST_CONTRIBUTOR)).isEqualTo("second-actor");
                    assertThat(document.getPropertyValue(SYS_CONTRIBUTORS))
                            .isEqualTo(List.of("first-actor", "second-actor"));
                    assertThat(document.getPropertyValue(SYS_TITLE)).isEqualTo("committed");
                });
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void createsReadsUpdatesAndRollsBackAgainstARealMemoryBackendWithoutRuntimeLookups() {
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            for (boolean caching : new boolean[] { false, true }) {
                runner.withPropertyValues("native.memory.cache=" + caching).run(context -> {
                    assertThat(context).hasNotFailed();
                    var sessions = context.getBean(CoreSessionService.class);
                    CoreSession session = sessions.createCoreSession(null, new SystemPrincipal());
                    var id = new AtomicReference<String>();
                    TransactionHelper.runInTransaction(() -> {
                        var document = session.createDocumentModel("/", "folder", "SysFolder");
                        document.create();
                        document.setPropertyValue(SYS_TITLE, "Created");
                        session.save();
                        id.set(document.getId());
                    });
                    var ref = new IdRef(id.get());
                    TransactionHelper.runInTransaction(() -> {
                        var document = session.getDocument(ref);
                        assertThat(document.getPropertyValue(SYS_TITLE)).isEqualTo("Created");
                        document.setPropertyValue(SYS_TITLE, "Committed");
                        session.save();
                    });
                    TransactionHelper.startTransaction();
                    try {
                        session.getDocument(ref).setPropertyValue(SYS_TITLE, "Rolled back");
                        session.save();
                    } finally {
                        TransactionHelper.setTransactionRollbackOnly();
                        TransactionHelper.commitOrRollbackTransaction();
                    }
                    TransactionHelper.runInTransaction(() ->
                            assertThat(session.getDocument(ref).getPropertyValue(SYS_TITLE)).isEqualTo("Committed"));
                });
            }
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
        assertThat(Framework.isInitialized()).isFalse();
    }

    @Test
    void independentContextsDoNotShareRepositoryStateOrTransactionSessions() {
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            runner.run(first -> runner.run(second -> {
                assertThat(first).hasNotFailed();
                assertThat(second).hasNotFailed();
                var firstSession = first.getBean(CoreSessionService.class).createCoreSession(null, new SystemPrincipal());
                var secondSession = second.getBean(CoreSessionService.class).createCoreSession(null, new SystemPrincipal());
                TransactionHelper.runInTransaction(() -> {
                    var document = firstSession.createDocumentModel("/", "only-first", "SysFolder");
                    document.create();
                    firstSession.save();
                    assertThat(secondSession.exists(new IdRef(document.getId()))).isFalse();
                    assertThat(((SessionImpl) firstSession).getSession())
                            .isNotSameAs(((SessionImpl) secondSession).getSession());
                    assertThat(first.getBean(DBSRepositoryServices.class).bufferedTasks())
                            .isNotSameAs(second.getBean(DBSRepositoryServices.class).bufferedTasks());
                });
            }));
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void bindsLegacyQueryAndDeltaPropertiesWithoutGlobalRuntimeReads() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.withPropertyValues("com.hyland.openarch.dbs.query.log_min_duration_ms=25",
                    "com.hyland.openarch.core.delta.disabled=true").run(context -> {
                        assertThat(context.getBean(DBSRepositoryServices.class).queryLogMinDurationNanos())
                                .isEqualTo(25_000_000);
                        assertThat(context.getBean(DBSRepositoryServices.class).deltasDisabled()).isTrue();
                    });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void runsNativeScrollerAndBatchProcessorsAgainstTheRealRepository() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.withConfiguration(AutoConfigurations.of(TaskServiceAutoConfiguration.class,
                    DefaultTaskProcessorsAutoConfiguration.class)).run(context -> {
                        assertThat(context).hasNotFailed();
                        var session = context.getBean(CoreSessionService.class)
                                             .createCoreSession(null, new SystemPrincipal());
                        var id = new AtomicReference<String>();
                        TransactionHelper.runInTransaction(() -> {
                            var document = session.createDocumentModel("/", "background", "SysFolder");
                            document.create();
                            document.setPropertyValue(SYS_TITLE, "Before");
                            session.save();
                            id.set(document.getId());
                        });
                        TaskService tasks = context.getBean(TaskService.class);
                        var command = new ScrollerTask.Builder("setProperties",
                                "SELECT sys_id FROM SysContent WHERE sys_id = '" + id.get() + "'", "native", SYSTEM_USERNAME)
                                .param(SYS_TITLE, "After").build();
                        tasks.submitTask(command);
                        assertThat(tasks.awaitCompletion(Duration.ofSeconds(10))).isTrue();
                        assertThat(tasks.getStatus(command.getTaskId()).getState()).isEqualTo(TaskStatus.State.COMPLETED);
                        assertThat(tasks.getStatus(command.getTaskId()).getErrorCount()).isZero();
                        assertThat(tasks.getStatus(command.getTaskId()).getErrorMessage()).isNull();
                        TransactionHelper.runInTransaction(() -> assertThat(
                                session.getDocument(new IdRef(id.get())).getPropertyValue(SYS_TITLE)).isEqualTo("After"));
                    });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void reconnectsRealDocumentsForNativePostCommitListenersInBothExecutionModes() {
        for (boolean bulk : new boolean[] { false, true }) {
            var observed = new ConcurrentLinkedQueue<String>();
            PostCommitEventListener listener = bundle -> {
                try (var legacy = mockStatic(Framework.class)) {
                    var event = bundle.peek();
                    var context = (DocumentEventContext) event.getContext();
                    String title = (String) context.getSourceDocument().getPropertyValue(SYS_TITLE);
                    assertThat(context.getCoreSession().getPrincipal()).isInstanceOf(SystemPrincipal.class);
                    legacy.verifyNoInteractions();
                    observed.add(title);
                }
            };
            runner.withPropertyValues("com.hyland.openarch.ecm.core.event.tx.PostCommitExecutor.timeoutMs=5000")
                  .withBean(EventListenerDescriptor.class, () -> new EventListenerDescriptor("native-post", 0,
                          Set.of(DOCUMENT_CREATED), listener, null, null, false))
                  .run(context -> {
                      context.getBean(EventServiceImpl.class).setBulkModeEnabled(bulk);
                      var session = context.getBean(CoreSessionService.class)
                                           .createCoreSession(null, new SystemPrincipal());
                      TransactionHelper.runInTransaction(() -> {
                          var document = session.createDocumentModel("/", "post-commit", "SysFolder");
                          document.create();
                          document.setPropertyValue(SYS_TITLE, "After commit");
                          session.save();
                      });
                      assertThat(observed).containsExactly("After commit");
                  });
        }
    }

    @Test
    void nativeTrashPropagatesToDescendantsThroughItsRealBackgroundProcessor() {
        runner.withConfiguration(AutoConfigurations.of(TaskServiceAutoConfiguration.class,
                DefaultTaskProcessorsAutoConfiguration.class, DocumentEventTasksAutoConfiguration.class,
                CoreTaskProcessorsAutoConfiguration.class)).run(context -> {
                    assertThat(context).hasNotFailed();
                    var session = context.getBean(CoreSessionService.class).createCoreSession(null, new SystemPrincipal());
                    var parent = new AtomicReference<String>();
                    var child = new AtomicReference<String>();
                    TransactionHelper.runInTransaction(() -> {
                        var folder = session.createDocumentModel("/", "trash-parent", "SysFolder");
                        folder.create();
                        parent.set(folder.getId());
                        var nested = session.createDocumentModel("/trash-parent", "child", "SysFolder");
                        nested.create();
                        child.set(nested.getId());
                        session.save();
                    });
                    TransactionHelper.runInTransaction(() -> context.getBean(TrashService.class)
                            .trashDocuments(List.of(session.getDocument(new IdRef(parent.get())))));
                    assertThat(context.getBean(TaskService.class).awaitCompletion(Duration.ofSeconds(10))).isTrue();
                    TransactionHelper.runInTransaction(() -> {
                        assertThat(session.isTrashed(new IdRef(parent.get()))).isTrue();
                        assertThat(session.isTrashed(new IdRef(child.get()))).isTrue();
                    });
                });
    }

    @Test
    void nativeDeletionRemovesDeepDescendantsThroughItsRealBackgroundProcessor() {
        runner.withConfiguration(AutoConfigurations.of(TaskServiceAutoConfiguration.class,
                DefaultTaskProcessorsAutoConfiguration.class, CoreTaskProcessorsAutoConfiguration.class))
              .run(context -> {
                  assertThat(context).hasNotFailed();
                  var session = context.getBean(CoreSessionService.class).createCoreSession(null, new SystemPrincipal());
                  var root = new AtomicReference<String>();
                  var descendants = new ArrayList<String>();
                  TransactionHelper.runInTransaction(() -> {
                      var folder = session.createDocumentModel("/", "deletion-root", "SysFolder");
                      folder.create();
                      root.set(folder.getId());
                      session.createDocumentModel("/deletion-root", "branch", "SysFolder").create();
                      for (int i = 0; i < 25; i++) {
                          var nested = session.createDocumentModel("/deletion-root/branch", "child-" + i, "SysFolder");
                          nested.create();
                          descendants.add(nested.getId());
                      }
                      session.save();
                  });
                  TransactionHelper.runInTransaction(() -> session.removeDocument(new IdRef(root.get())));
                  assertThat(context.getBean(TaskService.class).awaitCompletion(Duration.ofSeconds(10))).isTrue();
                  assertThat(context.getBean(TaskServiceImpl.class).getStatuses(SYSTEM_USERNAME)).allSatisfy(status ->
                          assertThat(status.getErrorMessage()).as(status.getId()).isNull());
                  TransactionHelper.runInTransaction(() -> descendants.forEach(id ->
                          assertThat(session.exists(new IdRef(id))).isFalse()));
              });
    }

    @Configuration(proxyBeanMethods = false)
    static class MemoryAssembly {
        @Bean
        Repository memoryRepository(ObjectProvider<DBSRepositoryServices> services, Environment environment) {
            boolean caching = environment.getProperty("native.memory.cache", Boolean.class, false);
            RepositoryFactory factory = () -> {
                var descriptor = new MemRepositoryDescriptor();
                descriptor.name = "native";
                descriptor.isFulltextDisabled = true;
                var repository = new MemRepository(descriptor, services.getObject());
                if (!caching) {
                    return repository;
                }
                descriptor.cacheTTL = 20L;
                descriptor.cacheMaxSize = 10000L;
                descriptor.cacheConcurrencyLevel = 16;
                return new DBSCachingRepository(repository, descriptor);
            };
            return new Repository("native", "Native memory repository", true, false, factory, new PoolConfiguration());
        }

    }

    @Configuration(proxyBeanMethods = false)
    static class BlobAssembly {

        @Bean
        BlobProviderConfiguration nativeBlobProvider(BlobStoreServices services, Environment environment) {
            Supplier<? extends BlobProvider> factory = switch (environment.getProperty("native.blob.backend", "memory")) {
                case "memory" -> () -> new InMemoryBlobProvider(services);
                case "local" -> () -> new LocalBlobProvider(services,
                        Path.of(environment.getRequiredProperty("native.blob.data")));
                default -> throw new IllegalArgumentException("Unknown native blob backend");
            };
            return new BlobProviderConfiguration("native", factory,
                    Map.of("transactional", environment.getProperty("native.blob.transactional", "false"),
                            "test-caching", environment.getProperty("native.blob.cache", "false")));
        }
    }
}
