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
package com.hyland.openarch.ecm.core.event.raiser;

import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_UPDATED;
import static com.hyland.openarch.ecm.core.api.event.DocumentEventTypes.DOCUMENT_BLOB_MODIFIED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.argThat;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.event.EventService;
import com.hyland.openarch.ecm.core.event.config.DocumentEventRaiserAutoConfiguration;
import com.hyland.openarch.ecm.core.event.config.DocumentEventSenderAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;

class LegacyDocumentEventRaiserServiceTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(DocumentEventRaiserAutoConfiguration.class,
                    DocumentEventSenderAutoConfiguration.class, LegacyDocumentEventSenderAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void springDefaultsDelegateToLateSuppliedSenderOwnersWithoutAcquisitionAtAssembly() {
        var events = mock(EventService.class);
        var session = mock(CoreSession.class);
        var sessions = mock(CoreSessionAccess.class);
        when(sessions.getSystemSession("repo")).thenReturn(session);
        when(session.getRepositoryName()).thenReturn("repo");
        when(session.getDocument(new IdRef("doc"))).thenReturn(mock(DocumentModel.class));
        when(session.getDocument(new IdRef("blob"))).thenReturn(mock(DocumentModel.class));
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(DocumentEventSenderService.class)
                    .hasSingleBean(DocumentEventRaiserService.class);
            assertThat(context.getBean(DocumentEventSenderService.class))
                    .isInstanceOf(DocumentEventSenderComponent.class);
            context.getBeanProvider(LegacyServiceBinding.class).stream().forEach(binding ->
                    assertThat(binding.resolve()).isSameAs(context.getBean(binding.serviceType())));
            verifyNoInteractions(events, sessions);
            context.getBeanFactory().registerSingleton("receivingEventService", events);
            context.getBeanFactory().registerSingleton("receivingCoreSessionAccess", sessions);
            context.getBean(DocumentEventRaiserService.class).raiseEvent(new DocumentEventRaiserContext(session,
                    null, Map.of("doc", Map.of("kind", "property")), Map.of("blob", Map.of("kind", "blob")),
                    Set.of("doc"), null, null, null));
        });
        verify(events).fireEvent(argThat(event -> event.getName().equals(DOCUMENT_UPDATED)));
        verify(events).fireEvent(argThat(event -> event.getName().equals(DOCUMENT_BLOB_MODIFIED)));
    }

    @Test
    void springContributionReplacementRetainsDelegationAndShutdown() {
        var input = new DocumentEventRaiserContext(null, null, null, null, Set.of(), null, null, null);
        var receivedContext = new AtomicReference<DocumentEventRaiserContext>();
        DocumentEventRaiser raiser = receivedContext::set;
        runner.withBean(DocumentEventSenderService.class, () -> mock(DocumentEventSenderService.class))
                .withBean("documentUpdatedEventRaiser", DocumentEventRaiser.class, () -> raiser).run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(DocumentUpdatedEventRaiser.class);
                    var service = context.getBean(DocumentEventRaiserService.class);
                    service.raiseEvent(input);
                    assertThat(receivedContext.get()).isSameAs(input);
                    context.getSourceApplicationContext().close();
                    receivedContext.set(null);
                    service.raiseEvent(input);
                    assertThat(receivedContext.get()).isNull();
                });
    }

    @Test
    void suppliedRaiserServiceSuppressesDefaultContributions() {
        var supplied = mock(DocumentEventRaiserService.class);
        runner.withBean(DocumentEventRaiserService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(DocumentUpdatedEventRaiser.class)
                    .doesNotHaveBean(DocumentBlobModifiedEventRaiser.class);
            assertThat(context.getBean(DocumentEventRaiserService.class)).isSameAs(supplied);
        });
    }
}
