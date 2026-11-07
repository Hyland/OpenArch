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
package com.hyland.openarch.ecm.core.event.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;

class LegacyPostCommitEventExecutorTest {

    private final CoreSessionAccess sessions = mock(CoreSessionAccess.class);

    @Test
    void retainsProductionAndTestDefaultsAndExplicitTimeoutPrecedence() throws Exception {
        var environment = new MockEnvironment();
        var production = new LegacyPostCommitEventExecutor(environment, () -> sessions);
        var testing = new LegacyPostCommitEventExecutor(
                new MockEnvironment().withProperty("com.hyland.openarch.runtime.testing", "true"), () -> sessions);
        var explicit = new LegacyPostCommitEventExecutor(new MockEnvironment()
                .withProperty("com.hyland.openarch.runtime.testing", "true")
                .withProperty(PostCommitEventExecutor.TIMEOUT_MS_PROP, "42"), () -> sessions);
        try {
            assertThat(production.getDefaultTimeoutMs()).isEqualTo(300);
            assertThat(production.getBulkTimeoutMillis()).isEqualTo(600000);
            assertThat(testing.getDefaultTimeoutMs()).isEqualTo(60000);
            assertThat(explicit.getDefaultTimeoutMs()).isEqualTo(42);
        } finally {
            production.shutdown(0);
            testing.shutdown(0);
            explicit.shutdown(0);
        }
    }

    @Test
    void cachesNormalTimeoutOnFirstUseButRereadsBulkTimeoutFromItsOwner() throws Exception {
        var environment = new MockEnvironment();
        var executor = new LegacyPostCommitEventExecutor(environment, () -> sessions);
        try {
            environment.setProperty(PostCommitEventExecutor.TIMEOUT_MS_PROP, "42");
            environment.setProperty(PostCommitEventExecutor.BULK_TIMEOUT_PROP, "43");
            assertThat(executor.getDefaultTimeoutMs()).isEqualTo(42);
            assertThat(executor.getBulkTimeoutMillis()).isEqualTo(43000);
            environment.setProperty(PostCommitEventExecutor.TIMEOUT_MS_PROP, "44");
            environment.setProperty(PostCommitEventExecutor.BULK_TIMEOUT_PROP, "45");
            assertThat(executor.getDefaultTimeoutMs()).isEqualTo(42);
            assertThat(executor.getBulkTimeoutMillis()).isEqualTo(45000);
        } finally {
            executor.shutdown(0);
        }
    }

    @Test
    void malformedUsedSettingsFailWithoutSilentDefaults() throws Exception {
        var executor = new LegacyPostCommitEventExecutor(new MockEnvironment()
                .withProperty(PostCommitEventExecutor.TIMEOUT_MS_PROP, "bad")
                .withProperty(PostCommitEventExecutor.BULK_TIMEOUT_PROP, "bad"), () -> sessions);
        try {
            assertThatThrownBy(executor::getDefaultTimeoutMs).isInstanceOf(NumberFormatException.class);
            assertThatThrownBy(executor::getBulkTimeoutMillis).isInstanceOf(NumberFormatException.class);
        } finally {
            executor.shutdown(0);
        }
    }

    @Test
    void rejectsMissingOwnersBeforeCreatingAnExecutor() {
        assertThatThrownBy(() -> new LegacyPostCommitEventExecutor(null, () -> sessions))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new LegacyPostCommitEventExecutor(new MockEnvironment(), null))
                .isInstanceOf(NullPointerException.class);
    }
}
