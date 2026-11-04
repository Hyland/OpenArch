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
package com.hyland.openarch.rest.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.rest.model.validation.ModelValidator;
import com.hyland.openarch.runtime.api.Framework;

import tools.jackson.databind.ObjectMapper;

class NativeModelApiBoundaryTest {

    @Test
    void nativeModelServicesRequireContextOwnedTypeAndRepositoryManagers() {
        var services = new StaticListableBeanFactory();
        var environment = new MockEnvironment().withProperty("openarch.runtime.mode", "native");
        var modelManager = new ModelManager(services.getBeanProvider(TypeService.class),
                services.getBeanProvider(ObjectResolverService.class), environment);
        var api = new ModelAPI(mock(ModelManager.class), mock(ModelValidator.class), new ObjectMapper(),
                services.getBeanProvider(RepositoryManager.class), environment);

        try (var legacy = mockStatic(Framework.class)) {
            assertThatThrownBy(() -> modelManager.getContentModel("repository"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("TypeService bean is required in native mode");
            assertThatThrownBy(() -> api.doGet("repository"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("RepositoryManager bean is required in native mode");
            legacy.verifyNoInteractions();
        }
    }
}
