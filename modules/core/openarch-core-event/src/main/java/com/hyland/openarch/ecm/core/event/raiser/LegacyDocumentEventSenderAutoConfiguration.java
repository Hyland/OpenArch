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

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.ObjectProvider;

import com.hyland.openarch.ecm.core.event.config.DocumentEventRaiserAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.event.EventService;

/** Spring-owned compatibility sender with deferred receiving repository and event owners. */
@AutoConfiguration(before = DocumentEventRaiserAutoConfiguration.class)
@ConditionalOnProperty(name = "openarch.runtime.mode", havingValue = "legacy")
public class LegacyDocumentEventSenderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(DocumentEventSenderService.class)
    DocumentEventSenderComponent legacyDocumentEventSender(ObjectProvider<EventService> events,
            ObjectProvider<CoreSessionAccess> sessions) {
        return new DocumentEventSenderComponent(() -> events.getObject(),
                name -> sessions.getObject().getSystemSession(name));
    }

    @Bean
    LegacyServiceBinding<DocumentEventSenderService> legacyDocumentEventSenderBinding(
            ObjectProvider<DocumentEventSenderService> service) {
        return new LegacyServiceBinding<>(DocumentEventSenderService.class, service::getObject);
    }

    @Bean
    LegacyServiceBinding<DocumentEventRaiserService> legacyDocumentEventRaiserBinding(
            ObjectProvider<DocumentEventRaiserService> service) {
        return new LegacyServiceBinding<>(DocumentEventRaiserService.class, service::getObject);
    }
}
