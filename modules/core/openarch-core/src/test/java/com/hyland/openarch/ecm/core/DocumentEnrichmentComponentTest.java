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

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.hyland.openarch.ecm.core.api.DocumentEnricher;
import com.hyland.openarch.ecm.core.api.DocumentEnrichmentContext;

/**
 * Mock-based unit tests for {@link DocumentEnrichmentComponent}.
 */
public class DocumentEnrichmentComponentTest {

    @Test
    void enrichOnCreate_fansOutToAllEnrichersInRegistrationOrder() {
        var enricherA = mock(DocumentEnricher.class);
        var enricherB = mock(DocumentEnricher.class);
        var context = mock(DocumentEnrichmentContext.class);
        var component = new DocumentEnrichmentComponent(List.of(enricherA, enricherB));
        component.start();

        component.enrichOnCreate(context);

        InOrder inOrder = inOrder(enricherA, enricherB);
        inOrder.verify(enricherA).onCreate(context);
        inOrder.verify(enricherB).onCreate(context);
        inOrder.verifyNoMoreInteractions();
    }

    @Test
    void enrichOnUpdate_fansOutToAllEnrichersInRegistrationOrder() {
        var enricherA = mock(DocumentEnricher.class);
        var enricherB = mock(DocumentEnricher.class);
        var context = mock(DocumentEnrichmentContext.class);
        var component = new DocumentEnrichmentComponent(List.of(enricherA, enricherB));
        component.start();

        component.enrichOnUpdate(context);

        InOrder inOrder = inOrder(enricherA, enricherB);
        inOrder.verify(enricherA).onUpdate(context);
        inOrder.verify(enricherB).onUpdate(context);
        inOrder.verifyNoMoreInteractions();
    }
}
