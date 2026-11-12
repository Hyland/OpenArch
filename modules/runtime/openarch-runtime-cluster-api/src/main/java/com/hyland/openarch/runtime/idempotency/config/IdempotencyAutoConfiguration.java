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
package com.hyland.openarch.runtime.idempotency.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;

import com.hyland.openarch.runtime.idempotency.IdempotencyHandler;
import com.hyland.openarch.runtime.idempotency.KeyValueStoreIdempotencyHandler;
import com.hyland.openarch.runtime.kv.KeyValueService;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

@AutoConfiguration(after = KeyValueAutoConfiguration.class)
public class IdempotencyAutoConfiguration {

    @Bean
    @Lazy
    @ConditionalOnMissingBean(IdempotencyHandler.class)
    public IdempotencyHandler idempotencyHandler(KeyValueService keys) {
        return new KeyValueStoreIdempotencyHandler(keys, IdempotencyHandler.DEFAULT_STORE_NAME,
                IdempotencyHandler.DEFAULT_IDEMPOTENCY_NAMESPACE, IdempotencyHandler.DEFAULT_TTL);
    }
}
