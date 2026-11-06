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
package com.hyland.openarch.ecm.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.SharedMetricRegistries;

import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.repository.PoolConfiguration;
import com.hyland.openarch.ecm.core.api.repository.Repository;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManagerImpl;
import com.hyland.openarch.ecm.core.api.trash.TrashService;
import com.hyland.openarch.ecm.core.config.CoreSessionServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.model.InternalSession;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.ecm.core.schema.DocumentType;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.security.SecurityPolicyService;
import com.hyland.openarch.ecm.core.security.SecurityService;
import com.hyland.openarch.ecm.core.storage.dbs.DBSDocument;
import com.hyland.openarch.runtime.api.Framework;

class NativeCoreSessionTest {

    @Test
    void legacyDeletionCountersAreSharedPerRepository() {
        String repositoryName = "legacy-session-metrics-test-" + UUID.randomUUID();

        var first = LegacyCoreSessionServices.deletionCounter(repositoryName);
        var second = LegacyCoreSessionServices.deletionCounter(repositoryName);
        first.inc();
        second.inc();

        assertThat(second).isSameAs(first);
        assertThat(LegacyCoreSessionServices.metrics().getCounters().get(MetricName.build("nuxeo", "repositories",
                "repository", "documents", "delete").tagged("repository", repositoryName)).getCount()).isEqualTo(2);
    }

    @Test
    void sessionsAndRefreshedModelsKeepTheirInjectedContext() {
        var fixture = new Fixture();
        var refreshed = mock(DBSDocument.class);
        when(refreshed.getRepositoryName()).thenReturn("repo");
        when(refreshed.getId()).thenReturn("doc");
        try (var legacy = mockStatic(Framework.class)) {
            var session = new SessionImpl("repo", fixture.principal, fixture.services);
            var model = (DocumentImpl) session.getDocument(new IdRef("doc"));
            when(fixture.internal.getDocumentByUUID("doc")).thenReturn(refreshed);
            model.refresh();
            assertThat(model.getInternalDocument()).isSameAs(refreshed);
            assertThat(model.getCoreSession().getSchemaManager()).isSameAs(fixture.schema);
            assertThat(model.getCoreSession().getPrincipal()).isSameAs(fixture.principal);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void documentCreationUsesInjectedEnrichmentAndSecurity() {
        var fixture = new Fixture();
        var policies = mock(SecurityPolicyService.class);
        when(fixture.security.getSecurityPolicyService("repo")).thenReturn(policies);
        try (var legacy = mockStatic(Framework.class)) {
            var model = new DocumentImpl(fixture.document, fixture.principal, fixture.services) {
                @Override
                protected void sanitizeNameAndTitle() {
                }
            };
            model.create();
            verify(fixture.enrichment).enrichOnCreate(any());
            verify(policies).setSecurityPolicies(model);
            verify(fixture.document).create();
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void deletionMetricsBelongToTheirContextAndDoNotTouchSharedRegistries() {
        var first = new Fixture();
        var second = new Fixture();
        try (var legacy = mockStatic(Framework.class); var shared = mockStatic(SharedMetricRegistries.class)) {
            var firstSession = new SessionImpl("repo", first.principal, first.services);
            var secondSession = new SessionImpl("repo", second.principal, second.services);
            firstSession.removeDocument(new IdRef("doc"));
            firstSession.removeDocument(new IdRef("doc"));
            secondSession.removeDocument(new IdRef("doc"));
            assertThat(first.metrics.getCounters().values()).singleElement().satisfies(counter ->
                    assertThat(counter.getCount()).isEqualTo(2));
            assertThat(second.metrics.getCounters().values()).singleElement().satisfies(counter ->
                    assertThat(counter.getCount()).isEqualTo(1));
            legacy.verifyNoInteractions();
            shared.verifyNoInteractions();
        }
    }

    @Test
    void trashLookupUsesItsInjectedProvider() {
        var fixture = new Fixture();
        var ref = new IdRef("doc");
        var session = new SessionImpl("repo", fixture.principal, fixture.services);
        when(fixture.trash.isTrashed(session, ref)).thenReturn(true);
        try (var legacy = mockStatic(Framework.class)) {
            assertThat(session.isTrashed(ref)).isTrue();
            verify(fixture.trash).isTrashed(session, ref);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void nativeFactoryResolvesDefaultMetadataAndReportsTheOwningPool() {
        var fixture = new Fixture();
        var manager = new RepositoryManagerImpl(List.of(
                new Repository("repo", "Repository", true, false, null, new PoolConfiguration())));
        manager.start();
        when(fixture.repositories.getActiveSessionsCount()).thenReturn(7);
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .withConfiguration(AutoConfigurations.of(CoreSessionServiceAutoConfiguration.class))
                .withBean(RepositoryManager.class, () -> manager)
                .withBean(RepositoryService.class, () -> fixture.repositories)
                .withBean(SecurityService.class, () -> fixture.security)
                .withBean(DocumentEnrichmentService.class, () -> fixture.enrichment)
                .withBean(EventService.class, () -> fixture.events)
                .withBean(TrashService.class, () -> fixture.trash)
                .withBean(MetricRegistry.class, () -> fixture.metrics).run(context -> {
                    var service = context.getBean(CoreSessionService.class);
                    var session = service.createCoreSession(null, fixture.principal);
                    assertThat(session.getRepositoryName()).isEqualTo("repo");
                    assertThat(session.getSchemaManager()).isSameAs(fixture.schema);
                    assertThat(service.getNumberOfOpenCoreSessions()).isEqualTo(7);
                });
    }

    static class Fixture {
        final RepositoryService repositories = mock(RepositoryService.class);
        final InternalSession internal = mock(InternalSession.class);
        final SecurityService security = mock(SecurityService.class);
        final DocumentEnrichmentService enrichment = mock(DocumentEnrichmentService.class);
        final EventService events = mock(EventService.class);
        final TrashService trash = mock(TrashService.class);
        final MetricRegistry metrics = new MetricRegistry();
        final RepositoryPrincipal principal = mock(RepositoryPrincipal.class);
        final DBSDocument document = mock(DBSDocument.class);
        final SchemaManager schema = mock(SchemaManager.class);
        final CoreSessionServices services = new CoreSessionServices(repositories, security, enrichment, events,
                () -> trash, metrics);

        Fixture() {
            when(repositories.getSession("repo")).thenReturn(internal);
            when(internal.getDocumentByUUID("doc")).thenReturn(document);
            when(internal.getSchemaManager()).thenReturn(schema);
            when(document.getRepositoryName()).thenReturn("repo");
            when(document.getId()).thenReturn("doc");
            when(document.hasPermission(eq(principal), anyString())).thenReturn(true);
            var type = mock(DocumentType.class);
            when(type.getName()).thenReturn("Doc");
            when(document.getType()).thenReturn(type);
            when(principal.isAdministrator()).thenReturn(true);
        }
    }
}
