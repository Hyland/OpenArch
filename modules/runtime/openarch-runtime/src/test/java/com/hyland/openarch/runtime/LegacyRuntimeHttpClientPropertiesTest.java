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
package com.hyland.openarch.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.httpclient.LegacyRuntimeHttpClientProperties;

class LegacyRuntimeHttpClientPropertiesTest {

    @Test
    void readsPropertyFromInitializedLegacyRuntime() {
        try (var framework = mockStatic(Framework.class)) {
            framework.when(Framework::isInitialized).thenReturn(true);
            framework.when(() -> Framework.getProperty("hxpr.httpclient.timeout.connect")).thenReturn("1234");

            assertEquals("1234", LegacyRuntimeHttpClientProperties.getProperty("hxpr.httpclient.timeout.connect"));
        }
    }

    @Test
    void returnsNullWhenLegacyRuntimeIsNotInitialized() {
        try (var framework = mockStatic(Framework.class)) {
            framework.when(Framework::isInitialized).thenReturn(false);

            assertNull(LegacyRuntimeHttpClientProperties.getProperty("hxpr.httpclient.timeout.connect"));
            framework.verify(() -> Framework.getProperty("hxpr.httpclient.timeout.connect"), never());
        }
    }
}
