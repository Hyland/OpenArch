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
package com.hyland.openarch.runtime.messagebus;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Configures the default in-memory Message Bus for OpenArch.
 * <p>
 * The {@code hxp.messagebus.provider} property selects the provider and defaults to {@code in-memory}.
 */
@AutoConfiguration
public class MessageBusAutoConfiguration {

    public static final String PROVIDER_PROPERTY = "hxp.messagebus.provider";

    @Bean
    @ConditionalOnMissingBean(MessageBusService.class)
    @ConditionalOnProperty(name = PROVIDER_PROPERTY, havingValue = "in-memory", matchIfMissing = true)
    public MessageBusService messageBusService() {
        return new InMemoryMessageBusProvider();
    }
}
