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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverService;
import com.hyland.openarch.rest.model.validation.ModelValidator;

import tools.jackson.databind.ObjectMapper;

class ModelApiBoundaryTest {

    @Test
    void servicesRequireContextOwnedTypeAndRepositoryManagersAtStartup() {
        new ApplicationContextRunner().withBean(ModelManager.class)
                .withBean(ObjectResolverService.class, () -> mock(ObjectResolverService.class))
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class).hasMessageContaining("TypeService"));
        new ApplicationContextRunner().withBean(ModelAPI.class)
                .withBean(ModelManager.class, () -> mock(ModelManager.class))
                .withBean(ModelValidator.class, () -> mock(ModelValidator.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                        .hasMessageContaining("RepositoryManager"));
    }
}
