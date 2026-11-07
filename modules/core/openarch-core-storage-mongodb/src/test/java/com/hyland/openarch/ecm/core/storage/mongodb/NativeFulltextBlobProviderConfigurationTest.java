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
package com.hyland.openarch.ecm.core.storage.mongodb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.storage.mongodb.config.FulltextBlobProviderAutoConfiguration;
class NativeFulltextBlobProviderConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(FulltextBlobProviderAutoConfiguration.class));

    @Test
    void retainsLegacyContributionGateRatherThanChangingRepositoryStorageFlags() {
        runner.withPropertyValues("nuxeo.dbs.fulltext.storedInBlob=true").run(context -> assertThat(context)
                .hasNotFailed().doesNotHaveBean(BlobProviderConfiguration.class).doesNotHaveBean(BlobDispatcherRule.class));
    }

    @Test
    void usesSelectedDefaultFactoryAndOriginalLocalPathAndKeyProperties() {
        var defaults = new BlobProviderConfiguration("default", () -> mock(BlobProvider.class), Map.of());
        runner.withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withPropertyValues("nuxeo.vcs.fulltext.storedInBlob=true", "nuxeo.binarystores.root=/tmp/native-blobs",
                        "nuxeo.core.binarymanager_key=example-test-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var definition = context.getBean("fulltextBlobProvider", BlobProviderConfiguration.class);
                    assertThat(definition.factory()).isSameAs(defaults.factory());
                    assertThat(definition.properties()).containsEntry("path", "/tmp/native-blobs/fulltext")
                            .containsEntry("key", "example-test-key");
                    assertThat(context.getBean("fulltextBlobDispatchRule", BlobDispatcherRule.class))
                            .isEqualTo(new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "fulltext"));
                });
    }

    @Test
    void explicitProviderAndRuleBeansReplaceDefaults() {
        var supplied = new BlobProviderConfiguration("fulltext", () -> mock(BlobProvider.class), Map.of());
        var rule = new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "custom");
        runner.withPropertyValues("nuxeo.vcs.fulltext.storedInBlob=true")
                .withBean("fulltextBlobProvider", BlobProviderConfiguration.class, () -> supplied)
                .withBean("fulltextBlobDispatchRule", BlobDispatcherRule.class, () -> rule)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(BlobProviderConfiguration.class)).isSameAs(supplied);
                    assertThat(context.getBean(BlobDispatcherRule.class)).isSameAs(rule);
                });
    }

    @Test
    void legacyModeUsesTypedRoutingAndProviderOwnership() {
        var defaults = new BlobProviderConfiguration("default", () -> mock(BlobProvider.class), Map.of());
        runner.withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withPropertyValues("nuxeo.vcs.fulltext.storedInBlob=true", "openarch.runtime.mode=legacy")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean("fulltextBlobProvider", BlobProviderConfiguration.class).factory())
                            .isSameAs(defaults.factory());
                    assertThat(context.getBean("fulltextBlobDispatchRule", BlobDispatcherRule.class))
                            .isEqualTo(new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "fulltext"));
                });
    }
}
