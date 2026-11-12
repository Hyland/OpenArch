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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentEventRaiserServiceImplTest {

    private DocumentEventRaiserServiceImpl component;

    /** Simple raiser that records the last context it received. */
    private static final class RecordingRaiser implements DocumentEventRaiser {

        private final AtomicReference<DocumentEventRaiserContext> lastContext = new AtomicReference<>();

        @Override
        public void raise(DocumentEventRaiserContext context) {
            lastContext.set(context);
        }
    }

    @BeforeEach
    void setUp() {
        component = new DocumentEventRaiserServiceImpl(List.of());
    }

    private DocumentEventRaiserContext newContext() {
        return new DocumentEventRaiserContext(null, null, null, null, Set.of(), null, null, null);
    }

    @Test
    void repeatedLifecycleCallsPreserveConfiguredRaisers() {
        var raiser = new RecordingRaiser();
        component = new DocumentEventRaiserServiceImpl(List.of(raiser));
        component.stop();
        component.start();
        component.start();
        var first = newContext();
        component.raiseEvent(first);
        assertThat(raiser.lastContext.get()).isSameAs(first);
        component.stop();
        component.stop();
        component.raiseEvent(newContext());
        assertThat(raiser.lastContext.get()).isSameAs(first);
        component.start();
        var second = newContext();
        component.raiseEvent(second);
        assertThat(raiser.lastContext.get()).isSameAs(second);
    }

    @Test
    void raiseEventDelegatesToAllRaisers() {
        RecordingRaiser updated = new RecordingRaiser();
        RecordingRaiser blob = new RecordingRaiser();
        component = new DocumentEventRaiserServiceImpl(List.of(updated, blob));
        component.start();

        DocumentEventRaiserContext context = newContext();
        component.raiseEvent(context);

        assertThat(updated.lastContext.get()).isSameAs(context);
        assertThat(blob.lastContext.get()).isSameAs(context);
    }
}
