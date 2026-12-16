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
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.blob.BlobDispatcher;
import com.hyland.openarch.ecm.core.blob.BlobDispatcherRule;
import com.hyland.openarch.ecm.core.blob.BlobProvider;
import com.hyland.openarch.ecm.core.blob.BlobProviderConfiguration;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.ecm.core.blob.LocalBlobStoreConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DefaultLocalBlobProviderAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.DocumentBlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.blob.config.BlobServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.model.InternalDocument;
import com.hyland.openarch.ecm.core.storage.mongodb.config.FulltextBlobProviderAutoConfiguration;
class FulltextBlobProviderConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FulltextBlobProviderAutoConfiguration.class));

    @Test
    void disabledStorageDoesNotRegisterProviderOrRule() {
        runner.withPropertyValues("nuxeo.dbs.fulltext.storedInBlob=false").run(context -> assertThat(context)
                .hasNotFailed().doesNotHaveBean(BlobProviderConfiguration.class).doesNotHaveBean(BlobDispatcherRule.class));
    }

    @Test
    void absentStoragePropertyDoesNotRegisterProviderOrRule() {
        runner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(BlobProviderConfiguration.class)
                .doesNotHaveBean(BlobDispatcherRule.class));
    }

    @Test
    void usesSelectedDefaultFactoryAndPropertiesWithSeparateNamespace() {
        var defaults = new BlobProviderConfiguration("default", () -> mock(BlobProvider.class),
                Map.of("path", "/tmp/integration-blobs/binaries", "key", "example-test-key",
                        "bucket", "custom-bucket", "namespace", "default"));
        runner.withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withPropertyValues("nuxeo.dbs.fulltext.storedInBlob=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var definition = context.getBean("fulltextBlobProvider", BlobProviderConfiguration.class);
                    assertThat(definition.factory()).isSameAs(defaults.factory());
                    assertThat(definition.properties()).containsEntry("path", "/tmp/integration-blobs/binaries")
                            .containsEntry("key", "example-test-key").containsEntry("bucket", "custom-bucket")
                            .containsEntry("namespace", "fulltext");
                    assertThat(defaults.properties()).containsEntry("namespace", "default");
                    assertThat(context.getBean("fulltextBlobDispatchRule", BlobDispatcherRule.class))
                            .isEqualTo(new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "fulltext", true));
                });
    }

    @Test
    void localFulltextStorageUsesSeparateDirectory(@TempDir Path directory) {
        runner.withConfiguration(AutoConfigurations.of(DefaultLocalBlobProviderAutoConfiguration.class))
                .withBean(BlobStoreServices.class, () -> mock(BlobStoreServices.class))
                .withPropertyValues("nuxeo.dbs.fulltext.storedInBlob=true", "nuxeo.binarystores.root=" + directory)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var defaults = context.getBean("defaultBlobProvider", BlobProviderConfiguration.class);
                    var fulltext = context.getBean("fulltextBlobProvider", BlobProviderConfiguration.class);
                    var defaultStorage = new LocalBlobStoreConfiguration(defaults.properties(), directory);
                    var fulltextStorage = new LocalBlobStoreConfiguration(fulltext.properties(), directory);
                    assertThat(defaultStorage.storageDir).isEqualTo(directory.resolve("binaries/data"));
                    assertThat(fulltextStorage.storageDir).isEqualTo(directory.resolve("binaries_fulltext/data"));
                });
    }

    @Test
    void fulltextRoutingPreservesRepositoryProvidersForOrdinaryAndLegacyBlobs() {
        var defaults = new BlobProviderConfiguration("default", () -> mock(BlobProvider.class), Map.of());
        var repositories = mock(RepositoryManager.class);
        var names = List.of("default_vocabularies", "default_configuration", "default", "custom");
        when(repositories.getRepositoryNames()).thenReturn(names);
        runner.withConfiguration(AutoConfigurations.of(BlobServiceAutoConfiguration.class,
                DocumentBlobServiceAutoConfiguration.class))
                .withBean("defaultBlobProvider", BlobProviderConfiguration.class, () -> defaults)
                .withBean(BlobService.class, () -> mock(BlobService.class))
                .withBean(RepositoryManager.class, () -> repositories)
                .withPropertyValues("nuxeo.dbs.fulltext.storedInBlob=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var dispatcher = context.getBean(BlobDispatcher.class);
                    for (String name : names) {
                        var document = mock(InternalDocument.class);
                        when(document.getRepositoryName()).thenReturn(name);
                        var ordinary = dispatcher.getBlobProvider(document, null, "sysfile_blob");
                        assertThat(ordinary.providerId).isEqualTo(name);
                        assertThat(ordinary.addPrefix).isFalse();
                        assertThat(dispatcher.getBlobProvider(name)).isEqualTo(name);
                        var fulltext = dispatcher.getBlobProvider(document, null, "sys_fulltextBinary");
                        assertThat(fulltext.providerId).isEqualTo("fulltext");
                        assertThat(fulltext.addPrefix).isTrue();
                    }
                    assertThat(dispatcher.getBlobProviderIds()).containsExactlyInAnyOrder("default",
                            "default_vocabularies", "default_configuration", "custom", "fulltext");
                });
    }

    @Test
    void explicitProviderAndRuleBeansReplaceDefaults() {
        var supplied = new BlobProviderConfiguration("fulltext", () -> mock(BlobProvider.class), Map.of());
        var rule = new BlobDispatcherRule("blob_xpath=sys_fulltextBinary", "custom");
        runner.withPropertyValues("nuxeo.dbs.fulltext.storedInBlob=true")
                .withBean("fulltextBlobProvider", BlobProviderConfiguration.class, () -> supplied)
                .withBean("fulltextBlobDispatchRule", BlobDispatcherRule.class, () -> rule)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(BlobProviderConfiguration.class)).isSameAs(supplied);
                    assertThat(context.getBean(BlobDispatcherRule.class)).isSameAs(rule);
                });
    }

}
