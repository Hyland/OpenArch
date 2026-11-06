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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.RuntimeService;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.model.ComponentManager;

class LegacyDocumentEventRaiserServiceTest {

    @Test
    void resolvesRaisersFromLegacyRegistryAndDelegates() {
        var runtime = mock(RuntimeService.class);
        var componentManager = mock(ComponentManager.class);
        var registry = mock(DocumentEventRaiserRegistry.class);
        var descriptor = mock(DocumentEventRaiserDescriptor.class);
        var context = new DocumentEventRaiserContext(null, null, null, null, Set.of(), null, null, null);
        var receivedContext = new AtomicReference<DocumentEventRaiserContext>();
        DocumentEventRaiser raiser = receivedContext::set;

        when(runtime.getComponentManager()).thenReturn(componentManager);
        when(componentManager.<DocumentEventRaiserRegistry>getExtensionPointRegistry(
                "com.hyland.openarch.ecm.core.event.raise.DocumentEventRaiserService", "raisers"))
                        .thenReturn(Optional.of(registry));
        when(registry.<DocumentEventRaiserDescriptor>getContributionValues()).thenReturn(List.of(descriptor));
        when(descriptor.getRaiser()).thenReturn(raiser);

        try (var framework = mockStatic(Framework.class)) {
            framework.when(Framework::getRuntime).thenReturn(runtime);

            var service = new LegacyDocumentEventRaiserService();
            service.start();
            service.raiseEvent(context);

            assertThat(receivedContext.get()).isSameAs(context);
            service.stop();
            receivedContext.set(null);
            service.raiseEvent(context);
            assertThat(receivedContext.get()).isNull();
        }
    }
}
