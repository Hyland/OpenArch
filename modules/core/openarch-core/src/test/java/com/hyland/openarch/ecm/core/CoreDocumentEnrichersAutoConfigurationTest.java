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

import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CONTRIBUTORS;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_CREATOR;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_LAST_CONTRIBUTOR;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYS_MODIFIED;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_CHUNKS;
import static com.hyland.openarch.ecm.core.api.DocumentConstants.SYSEMB_CHUNKS_VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.DocumentEnricher;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentContext;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentService;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.api.UpdateCondition;
import com.hyland.openarch.ecm.core.config.CoreDocumentEnrichersAutoConfiguration;
import com.hyland.openarch.ecm.core.config.DocumentEnrichmentAutoConfiguration;
import com.hyland.openarch.ecm.core.config.LegacyDocumentEnrichmentBridgeAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.ecm.core.schema.DocumentType;
class CoreDocumentEnrichersAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(CoreDocumentEnrichersAutoConfiguration.class, DocumentEnrichmentAutoConfiguration.class,
                    LegacyDocumentEnrichmentBridgeAutoConfiguration.class));

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void defaultsStampActingPrincipalsAndTimestampsAndRetainConditionalEmbeddingVersionUpdates(String mode) {
        var fixture = new Fixture();
        var created = Instant.parse("2026-01-01T10:00:00Z");
        var modified = created.plusSeconds(5);
        var first = new SystemPrincipal("first-actor");
        var second = new SystemPrincipal("second-actor");
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var service = context.getBean(DocumentEnrichmentService.class);
                    if ("legacy".equals(mode)) {
                        assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                    } else {
                        assertThat(context).doesNotHaveBean(LegacyServiceBinding.class);
                    }
                    service.enrichOnCreate(new DocumentEnrichmentContext(first, created, fixture.document, Map.of()));
                    assertThat(fixture.values).containsEntry(SYS_CREATED, created)
                            .containsEntry(SYS_CREATOR, "first-actor")
                            .containsEntry(SYS_MODIFIED, created)
                            .containsEntry(SYS_LAST_CONTRIBUTOR, "first-actor")
                            .containsEntry(SYS_CONTRIBUTORS, List.of("first-actor"))
                            .containsEntry(SYSEMB_CHUNKS_VERSION, 1L);
                    service.enrichOnUpdate(new DocumentEnrichmentContext(second, modified, fixture.document,
                            Map.of(SYSEMB_CHUNKS, "updated-chunks")));
                    assertThat(fixture.values).containsEntry(SYS_CREATED, created)
                            .containsEntry(SYS_CREATOR, "first-actor")
                            .containsEntry(SYS_MODIFIED, modified)
                            .containsEntry(SYS_LAST_CONTRIBUTOR, "second-actor")
                            .containsEntry(SYS_CONTRIBUTORS, List.of("first-actor", "second-actor"))
                            .containsEntry(SYSEMB_CHUNKS_VERSION, 2L);
                    verify(fixture.document)
                            .addUpdateCondition(UpdateCondition.hxql(SYSEMB_CHUNKS_VERSION + " = 1"), second);
                    service.enrichOnUpdate(new DocumentEnrichmentContext(second, modified, fixture.document, Map.of()));
                    assertThat(fixture.values.get(SYS_CONTRIBUTORS)).isEqualTo(List.of("first-actor", "second-actor"));
                    assertThat(fixture.values.get(SYSEMB_CHUNKS_VERSION)).isEqualTo(2L);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void applicationCanReplaceAnIndividualDefaultUsingItsSpringBeanName(String mode) {
        var override = mock(DocumentEnricher.class);
        var fixture = new Fixture();
        var input = new DocumentEnrichmentContext(new SystemPrincipal(), Instant.now(), fixture.document, Map.of());
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withBean("systemPropertiesEnricher", DocumentEnricher.class, () -> override).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(SystemPropertiesEnricher.class);
            context.getBean(DocumentEnrichmentService.class).enrichOnCreate(input);
            verify(override).onCreate(input);
            assertThat(fixture.values).doesNotContainKey(SYS_CREATED).containsEntry(SYSEMB_CHUNKS_VERSION, 1L);
        });
    }

    @Test
    void applicationCanReplaceTheEnrichmentService() {
        var override = mock(DocumentEnrichmentService.class);
        runner.withBean(DocumentEnrichmentService.class, () -> override).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(DocumentEnrichmentService.class)
                    .doesNotHaveBean(DocumentEnrichmentComponent.class);
            assertThat(context.getBean(DocumentEnrichmentService.class)).isSameAs(override);
        });
    }

    private static class Fixture {
        final Map<String, Object> values = new HashMap<>();

        final InternalDocument document = mock(InternalDocument.class);

        Fixture() {
            var type = mock(DocumentType.class);
            when(type.getName()).thenReturn("SysEmbeddings");
            when(document.getType()).thenReturn(type);
            when(document.getPropertyValue(anyString())).thenAnswer(invocation -> values.get(invocation.getArgument(0)));
            doAnswer(invocation -> {
                values.put(invocation.getArgument(0), invocation.getArgument(1));
                return null;
            }).when(document).setPropertyValue(anyString(), any());
        }
    }
}
