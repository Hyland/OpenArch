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
package com.hyland.openarch.ecm.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.LegacyCoreSessionService;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.config.CoreSessionServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.LegacyCoreSessionServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryService;
import com.hyland.openarch.runtime.api.Framework;

class LegacyCoreSessionServiceTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CoreSessionServiceAutoConfiguration.class,
                    LegacyCoreSessionServiceAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void factoryIsSpringOwnedAndDefersSessionAndPoolAcquisition() {
        var repositories = mock(RepositoryService.class);
        var principal = mock(RepositoryPrincipal.class);
        when(repositories.getActiveSessionsCount()).thenReturn(9);
        try (var framework = mockStatic(Framework.class);
                var sessions = mockConstruction(SessionImpl.class, (session, construction) ->
                        assertThat(construction.arguments()).isEqualTo(List.of("repo", principal)))) {
            runner.run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(CoreSessionService.class);
                var service = context.getBean(CoreSessionService.class);
                assertThat(service).isInstanceOf(LegacyCoreSessionService.class);
                assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
                framework.verifyNoInteractions();
                framework.when(() -> Framework.getService(RepositoryService.class)).thenReturn(repositories);
                assertThat(service.getNumberOfOpenCoreSessions()).isEqualTo(9);
                assertThat(service.createCoreSession("repo", principal)).isSameAs(sessions.constructed().getFirst());
            });
        }
    }

    @Test
    void overrideRetainsFrameworkBindingWithoutNativeCollaborators() {
        var supplied = mock(CoreSessionService.class);
        runner.withBean(CoreSessionService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(CoreSessionService.class);
            assertThat(context.getBean(CoreSessionService.class)).isSameAs(supplied);
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
    }
}
