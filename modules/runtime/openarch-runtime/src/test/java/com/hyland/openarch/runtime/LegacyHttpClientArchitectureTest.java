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

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class LegacyHttpClientArchitectureTest {

    @Test
    void frameworkPropertyAccessIsConfinedToLegacyAdapter() throws Exception {
        var source = Files.readString(
                Path.of("src/main/java/com/hyland/openarch/runtime/httpclient/HttpClientHelper.java"));
        assertFalse(source.contains("Framework."), "HttpClientHelper must use its named legacy property adapter");
    }
}
