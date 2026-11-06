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

import java.io.Serializable;
import java.util.Map;
import java.util.Set;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.event.LegacyEventRuntimeServices;

/** Resolves legacy event and system-session services before delegating to the native sender. */
final class LegacyDocumentEventSenderService implements DocumentEventSenderService {

    @Override
    public void sendDocumentEvents(String repositoryName, String eventName, Set<String> ids,
            RepositoryPrincipal principal,
            Map<String, Map<String, Serializable>> contextPropertiesById) {
        if (ids.isEmpty()) {
            return;
        }
        new DocumentEventSenderComponent(LegacyEventRuntimeServices.events(),
                LegacyEventRuntimeServices::systemSession)
                        .sendDocumentEvents(repositoryName, eventName, ids, principal, contextPropertiesById);
    }
}
