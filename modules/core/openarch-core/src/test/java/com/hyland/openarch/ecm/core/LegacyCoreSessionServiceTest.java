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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.api.CoreSessionService;
import com.hyland.openarch.ecm.core.api.CoreSessionServiceImpl;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.config.CoreSessionServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.config.LegacyCoreSessionServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.repository.RepositoryService;

class LegacyCoreSessionServiceTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(CoreSessionServiceAutoConfiguration.class,
                    LegacyCoreSessionServiceAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void factoryIsSpringOwnedAndDefersSessionAndPoolAcquisition() {
        var fixture = new NativeCoreSessionTest.Fixture();
        var manager = mock(RepositoryManager.class);
        when(manager.getDefaultRepositoryName()).thenReturn("repo");
        when(fixture.repositories.getActiveSessionsCount()).thenReturn(9);
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(CoreSessionService.class);
            var service = context.getBean(CoreSessionService.class);
            assertThat(service).isInstanceOf(CoreSessionServiceImpl.class);
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(service);
            assertThat(context.getBeanFactory().containsSingleton("coreSessionServices")).isFalse();
            var beans = context.getBeanFactory();
            beans.registerSingleton("receivingRepositoryService", fixture.repositories);
            beans.registerSingleton("receivingSecurityService", fixture.security);
            beans.registerSingleton("receivingEnrichmentService", fixture.enrichment);
            beans.registerSingleton("receivingEventService", fixture.events);
            beans.registerSingleton("receivingMetrics", fixture.metrics);
            beans.registerSingleton("receivingRepositoryManager", manager);
            assertThat(service.getNumberOfOpenCoreSessions()).isEqualTo(9);
            var named = service.createCoreSession("repo", fixture.principal);
            assertThat(named).isInstanceOf(SessionImpl.class);
            assertThat(named.getRepositoryName()).isEqualTo("repo");
            assertThat(named.getPrincipal()).isSameAs(fixture.principal);
            verify(manager, never()).getDefaultRepositoryName();
            var defaultSession = service.createCoreSession(null, fixture.principal);
            assertThat(defaultSession.getRepositoryName()).isEqualTo("repo");
            verify(fixture.repositories, never()).getSession("repo");
            assertThat(named.getSchemaManager()).isSameAs(fixture.schema);
            assertThat(context.getBean(CoreSessionServices.class).repositories()).isSameAs(fixture.repositories);
        });
    }

    @Test
    void missingExecutionOwnersFailWithoutGlobalAcquisition() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var service = context.getBean(CoreSessionService.class);
            assertThatThrownBy(service::getNumberOfOpenCoreSessions)
                    .hasRootCauseInstanceOf(NoSuchBeanDefinitionException.class)
                    .hasStackTraceContaining(RepositoryService.class.getName());
        });
    }

    @Test
    void suppliedFacadeOwnersSuppressDefaultCollaboratorAssembly() {
        var fixture = new NativeCoreSessionTest.Fixture();
        runner.withBean(CoreSessionServices.class, () -> fixture.services).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(CoreSessionServices.class);
            var service = context.getBean(CoreSessionService.class);
            assertThat(service.createCoreSession("repo", fixture.principal).getSchemaManager()).isSameAs(fixture.schema);
        });
    }

    @Test
    void overrideRetainsFrameworkBindingWithoutNativeCollaborators() {
        var supplied = mock(CoreSessionService.class);
        runner.withBean(CoreSessionService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(CoreSessionService.class);
            assertThat(context).doesNotHaveBean(CoreSessionServices.class);
            assertThat(context.getBean(CoreSessionService.class)).isSameAs(supplied);
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
    }
}
