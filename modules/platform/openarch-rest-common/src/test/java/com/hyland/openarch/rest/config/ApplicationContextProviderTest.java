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
package com.hyland.openarch.rest.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import java.nio.file.Path;

class ApplicationContextProviderTest {

    @Test
    void staticRestContextProviderIsRetired() {
        assertThat(Path.of("src/main/java/com/hyland/openarch/rest/config/ApplicationContextProvider.java"))
                .doesNotExist();
    }

    @Test
    void staticRuntimeContextHelperIsRetired() {
        assertThat(Path.of(
                "../openarch-spring-context/src/main/java/com/hyland/openarch/runtime/springboot/framework/ApplicationContextHelper.java"))
                .doesNotExist();
    }
}
