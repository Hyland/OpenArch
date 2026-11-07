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

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.validation.config.DocumentValidationAutoConfiguration;
import com.hyland.openarch.ecm.core.api.validation.config.LegacyDocumentValidationBridgeAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;

class DocumentValidationAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
            AutoConfigurations.of(DocumentValidationAutoConfiguration.class,
                    LegacyDocumentValidationBridgeAutoConfiguration.class));

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void enablesDocumentCreateAndSaveValidationByDefault(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .run(context -> {
                    var service = context.getBean(DocumentValidationService.class);
                    if ("legacy".equals(mode)) {
                        assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                    } else {
                        assertThat(context).doesNotHaveBean(LegacyServiceBinding.class);
                    }
                    assertThat(service.isActivated(DocumentValidationService.CTX_CREATEDOC, null)).isTrue();
                    assertThat(service.isActivated(DocumentValidationService.CTX_SAVEDOC, null)).isTrue();
                    assertThat(service.isActivated("unknown", null)).isFalse();
                });
    }

    @Test
    void retainsContextDefaultsAndPerCallForcing() {
        runner.withBean(ValidationActivation.class, () -> new ValidationActivation("saveDocument", true)).run(context -> {
            var service = context.getBean(DocumentValidationService.class);
            assertThat(service.isActivated("createDocument", null)).isTrue();
            assertThat(service.isActivated("saveDocument", null)).isTrue();
            assertThat(service.isActivated("unknown", null)).isFalse();
            assertThat(service.isActivated("saveDocument",
                    Map.of(DocumentValidationService.CTX_MAP_KEY, DocumentValidationService.Forcing.TURN_OFF))).isFalse();
            assertThat(service.isActivated("unknown",
                    Map.of(DocumentValidationService.CTX_MAP_KEY, DocumentValidationService.Forcing.TURN_ON))).isTrue();
            assertThat(service.isActivated("saveDocument",
                    Map.of(DocumentValidationService.CTX_MAP_KEY, DocumentValidationService.Forcing.USUAL))).isTrue();
        });
    }

    @Test
    void allowsExplicitOverridesOfDefaultContextsAndAdditionalActivations() {
        runner.withBean("disableCreateValidation", ValidationActivation.class,
                        () -> new ValidationActivation("createDocument", false))
              .withBean("enableCustomValidation", ValidationActivation.class,
                        () -> new ValidationActivation("customDocument", true))
              .run(context -> {
                  var service = context.getBean(DocumentValidationService.class);
                  assertThat(service.isActivated("createDocument", null)).isFalse();
                  assertThat(service.isActivated("saveDocument", null)).isTrue();
                  assertThat(service.isActivated("customDocument", null)).isTrue();
              });
    }

    @Test
    void rejectsDuplicateContextDefinitions() {
        var activation = new ValidationActivation("saveDocument", true);
        runner.withBean("first", ValidationActivation.class, () -> activation)
              .withBean("second", ValidationActivation.class, () -> activation).run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate validation context");
              });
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
