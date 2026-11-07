/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/) and others.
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
package com.hyland.openarch.web.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class LegacyRepositoryLoginRuntimeArchitectureTest {

    @Test
    void filterRuntimeServiceAcquisitionIsRetired() throws Exception {
        String source = Files.readString(Path.of("src/main/java/com/hyland/openarch/web/auth/RepositoryLoginFilter.java"));
        assertThat(source).doesNotContain("Framework.", "import com.hyland.openarch.runtime.api.Framework");
        assertThat(source).doesNotContain("SpringSecurityHelper");
        assertThat(Path.of("src/main/java/com/hyland/openarch/web/auth/LegacyRepositoryLoginRuntimeServices.java"))
                .doesNotExist();
        assertThat(source).doesNotContain("LegacyRepositoryLoginRuntimeServices", "public RepositoryLoginFilter()");
    }
}
