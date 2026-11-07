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
package com.hyland.openarch.runtime.cluster;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.cluster.config.ClusterNodeAutoConfiguration;

class LegacyClusterNodeOwnershipTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ClusterNodeAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy");

    @Test
    void firstCompatibilityLookupReturnsAStartedNodeWithoutRepeatingInitialization() {
        try (var framework = mockStatic(Framework.class)) {
            runner.run(context -> {
                framework.verifyNoInteractions();
                framework.when(() -> Framework.isBooleanPropertyTrue(ClusterService.CLUSTERING_ENABLED_OLD_PROP))
                        .thenReturn(true);
                framework.when(() -> Framework.getProperty(ClusterService.NODE_ID_OLD_PROP)).thenReturn(" community ");
                var service = context.getBean(LegacyServiceBinding.class).resolve();
                assertThat(service).isSameAs(context.getBean(ClusterService.class));
                assertThat(context.getBean(ClusterService.class).getNodeId()).isEqualTo("community");
                assertThat(context.getBean(ClusterService.class).isEnabled()).isTrue();
                framework.clearInvocations();
                context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                framework.verifyNoInteractions();
            });
        }
    }

    @Test
    void applicationOverrideIsBoundWithoutDefaultStartup() {
        var supplied = new BasicClusterService(true, "override");
        supplied.start();
        runner.withBean(ClusterService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ClusterService.class).doesNotHaveBean(ApplicationRunner.class);
            assertThat(context.getBean(LegacyServiceBinding.class).resolve()).isSameAs(supplied);
        });
    }
}
