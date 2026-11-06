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

import java.util.List;
import java.util.Set;

import com.hyland.openarch.ecm.core.event.LegacyEventRuntimeServices;

/** Resolves extension-point contributions for the legacy XML service registration. */
final class LegacyDocumentEventRaiserService implements DocumentEventRaiserService {

    private static final String COMPONENT_NAME =
            "com.hyland.openarch.ecm.core.event.raise.DocumentEventRaiserService";

    private static final String XP_RAISERS = "raisers";

    private volatile DocumentEventRaiserComponent service = new DocumentEventRaiserComponent(List.of());

    public void start() {
        DocumentEventRaiserRegistry registry;
        try {
            registry = LegacyEventRuntimeServices.extensionRegistry(COMPONENT_NAME, XP_RAISERS);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("No document event raiser registry", e);
        }
        List<DocumentEventRaiser> raisers = registry.<DocumentEventRaiserDescriptor> getContributionValues()
                .stream()
                .map(DocumentEventRaiserDescriptor::getRaiser)
                .toList();
        service = new DocumentEventRaiserComponent(raisers);
        service.start();
    }

    public void stop() {
        service.stop();
        service = new DocumentEventRaiserComponent(List.of());
    }

    @Override
    public void raiseEvent(DocumentEventRaiserContext context) {
        service.raiseEvent(context);
    }
}
