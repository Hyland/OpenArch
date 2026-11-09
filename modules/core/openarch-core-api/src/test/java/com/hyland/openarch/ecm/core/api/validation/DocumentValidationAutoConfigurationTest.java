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
package com.hyland.openarch.ecm.core.api.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.validation.config.DocumentValidationAutoConfiguration;

class DocumentValidationAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(DocumentValidationAutoConfiguration.class));

    @Test
    void createsDocumentValidationServiceByDefault() {
        runner.run(context -> assertThat(context).hasSingleBean(DocumentValidationService.class));
    }

    @Test
    void preservesAnApplicationValidationService() {
        DocumentValidationService supplied = mock(DocumentValidationService.class);
        runner.withBean(DocumentValidationService.class, () -> supplied).run(context -> {
            assertThat(context).hasSingleBean(DocumentValidationService.class);
            assertThat(context.getBean(DocumentValidationService.class)).isSameAs(supplied);
        });
    }
}
