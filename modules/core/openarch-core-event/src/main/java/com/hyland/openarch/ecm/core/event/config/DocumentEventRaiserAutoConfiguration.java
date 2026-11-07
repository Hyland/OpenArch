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
package com.hyland.openarch.ecm.core.event.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.event.raiser.DocumentBlobModifiedEventRaiser;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiser;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiserServiceImpl;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventRaiserService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventSenderService;
import com.hyland.openarch.ecm.core.event.raiser.DocumentUpdatedEventRaiser;

@AutoConfiguration
public class DocumentEventRaiserAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(DocumentEventRaiserService.class)
    static class DefaultDocumentEventRaiserConfiguration {

        @Bean
        @Order(0)
        @ConditionalOnMissingBean(name = "documentUpdatedEventRaiser")
        DocumentUpdatedEventRaiser documentUpdatedEventRaiser(DocumentEventSenderService sender) {
            return new DocumentUpdatedEventRaiser(sender);
        }

        @Bean
        @Order(10)
        @ConditionalOnMissingBean(name = "documentBlobModifiedEventRaiser")
        DocumentBlobModifiedEventRaiser documentBlobModifiedEventRaiser(DocumentEventSenderService sender) {
            return new DocumentBlobModifiedEventRaiser(sender);
        }

        @Bean(initMethod = "start", destroyMethod = "stop")
        DocumentEventRaiserServiceImpl documentEventRaiserService(ObjectProvider<DocumentEventRaiser> raisers) {
            return new DocumentEventRaiserServiceImpl(raisers.orderedStream().toList());
        }
    }
}
