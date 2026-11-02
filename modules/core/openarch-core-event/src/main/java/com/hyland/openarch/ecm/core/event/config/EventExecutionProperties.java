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

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("com.hyland.openarch.ecm.core.event")
public record EventExecutionProperties(@DefaultValue Shutdown shutdown, @DefaultValue Tx tx) {

    public record Shutdown(@DefaultValue("5000") long timeoutMillis) {
        public Shutdown {
            requireNonnegative(timeoutMillis);
        }
    }

    public record Tx(@DefaultValue PostCommitExecutor postCommitExecutor, @DefaultValue BulkExecutor bulkExecutor) {
    }

    public record PostCommitExecutor(@DefaultValue("300") int timeoutMs) {
        public PostCommitExecutor {
            requireNonnegative(timeoutMs);
        }
    }

    public record BulkExecutor(@DefaultValue("600") long timeout) {
        public BulkExecutor {
            requireNonnegative(timeout);
            Math.multiplyExact(timeout, 1000);
        }
    }

    private static void requireNonnegative(long timeout) {
        if (timeout < 0) {
            throw new IllegalArgumentException("Event execution timeouts must not be negative");
        }
    }
}
