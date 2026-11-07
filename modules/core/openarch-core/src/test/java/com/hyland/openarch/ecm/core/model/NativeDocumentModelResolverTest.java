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
package com.hyland.openarch.ecm.core.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.IdRef;
import com.hyland.openarch.ecm.core.config.CoreContentModelAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.core.schema.ContentModelResource;

class NativeDocumentModelResolverTest {

    @Test
    void moduleDiscoversResolversAndBootstrapInBothModes() throws Exception {
        assertThat(Files.readAllLines(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .contains(CoreContentModelAutoConfiguration.class.getName());
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(CoreContentModelAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy").run(context ->
                        assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverFactory.class)
                                .hasSingleBean(ContentModelResource.class));
    }

    @Test
    void opensNamedAndDefaultRepositoriesThroughTheReceivingScope() {
        var access = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        var document = mock(DocumentModel.class);
        var ref = new IdRef("document");
        when(access.getSession("repository")).thenReturn(session);
        when(access.getSession(null)).thenReturn(session);
        when(session.exists(ref)).thenReturn(true);
        when(session.getDocument(ref)).thenReturn(document);
        var resolver = new DocumentModelResolver(() -> access);
        resolver.configure(Map.of());
        try (var legacy = mockStatic(CoreInstance.class)) {
            assertSame(document, resolver.fetch("repository:document"));
            assertSame(document, resolver.fetch("document"));
            verify(access).getSession("repository");
            verify(access).getSession(null);
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void reusesAnExplicitMatchingSessionWithoutOpeningAnother() {
        var access = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        var document = mock(DocumentModel.class);
        var ref = new IdRef("document");
        when(session.getRepositoryName()).thenReturn("repository");
        when(session.exists(ref)).thenReturn(true);
        when(session.getDocument(ref)).thenReturn(document);
        var resolver = new DocumentModelResolver(() -> access);
        resolver.configure(Map.of());
        try (var legacy = mockStatic(CoreInstance.class)) {
            assertSame(document, resolver.fetch("repository:document", session));
            assertSame(document, resolver.fetch("document", session));
            verifyNoInteractions(access);
            legacy.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void factoryUsesLateReceivingOwnersAndCreatesIndependentResolverInstances(String mode) {
        var access = mock(CoreSessionAccess.class);
        var session = mock(CoreSession.class);
        var document = mock(DocumentModel.class);
        var ref = new IdRef("document");
        when(access.getSession("repository")).thenReturn(session);
        when(session.exists(ref)).thenReturn(true);
        when(session.getDocument(ref)).thenReturn(document);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(CoreContentModelAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withPropertyValues("openarch.runtime.mode=" + mode)
                .run(context -> {
                    var factory = context.getBean("documentResolver", ObjectResolverFactory.class);
                    var resolver = (DocumentModelResolver) factory.factory().get();
                    assertNotSame(resolver, factory.factory().get());
                    resolver.configure(Map.of());
                    verifyNoInteractions(access);
                    context.getBeanFactory().registerSingleton("receivingSessionAccess", access);
                    assertSame(document, resolver.fetch("repository:document"));
                    verify(access).getSession("repository");
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void suppliedFactorySuppressesDefaultResolverInBothModes(String mode) {
        var supplied = new ObjectResolverFactory("documentResolver", () ->
                new DocumentModelResolver(() -> mock(CoreSessionAccess.class)));
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(CoreContentModelAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean("documentResolver", ObjectResolverFactory.class, () -> supplied).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverFactory.class);
                    assertSame(supplied, context.getBean("documentResolver", ObjectResolverFactory.class));
                });
    }
}
