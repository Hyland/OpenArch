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
package com.hyland.openarch.ecm.core.blob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

import com.hyland.openarch.ecm.core.api.impl.blob.StringBlob;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.runtime.api.Framework;

class NativeBlobDispatcherConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DocumentBlobServiceAutoConfiguration.class))
            .withBean(BlobService.class, () -> mock(BlobService.class))
            .withBean(RepositoryManager.class, () -> mock(RepositoryManager.class));

    @Test
    void absentContributionsKeepRepositoryBasedDispatch() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(DefaultBlobDispatcher.class).useRepositoryName).isTrue();
        });
    }

    @Test
    void beanOrderingControlsFirstMatchAndDefaultFallbackWithoutRuntime() {
        try (var legacy = mockStatic(Framework.class)) {
            runner.withUserConfiguration(Routes.class).run(context -> {
                assertThat(context).hasNotFailed();
                var dispatcher = context.getBean(DefaultBlobDispatcher.class);
                var document = mock(InternalDocument.class);
                assertThat(dispatcher.getBlobProvider(document, new StringBlob("text"), "sys_fulltextBinary").providerId)
                        .isEqualTo("fulltext");
                assertThat(dispatcher.getBlobProvider(document, new StringBlob("file"), "sysfile_blob").providerId)
                        .isEqualTo("other");
                assertThat(dispatcher.getBlobProvider("repository")).isEqualTo("default");
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void conflictingConditionsFailAtStartupRatherThanSilentlyOverriding() {
        runner.withUserConfiguration(Routes.class)
                .withBean("conflict", BlobDispatcherRule.class,
                        () -> new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "unexpected"))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                            .hasStackTraceContaining("Conflicting blob dispatch rule");
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class Routes {
        @Bean
        @Order(200)
        BlobDispatcherRule broad() {
            return new BlobDispatcherRule("blob_xpath~*", "other");
        }

        @Bean
        @Order(100)
        BlobDispatcherRule specific() {
            return new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "fulltext");
        }
    }
}
