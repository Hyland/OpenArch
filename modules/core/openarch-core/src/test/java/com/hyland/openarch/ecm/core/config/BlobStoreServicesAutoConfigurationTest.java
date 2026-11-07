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
package com.hyland.openarch.ecm.core.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.async.tasks.ComputeDigestTask;
import com.hyland.openarch.ecm.core.blob.BlobService;
import com.hyland.openarch.ecm.core.blob.BlobStoreServices;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.kv.config.KeyValueAutoConfiguration;

class BlobStoreServicesAutoConfigurationTest {

    @Test
    void bindsTemporaryStorageAndSubmitsDigestRequestsWithoutRuntimeEvents(@TempDir Path directory) {
        var tasks = mock(TaskService.class);
        var blobs = mock(BlobService.class);
        var temporary = directory.resolve("temporary");
        new ApplicationContextRunner()
                    .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                    .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                            BlobStoreServicesAutoConfiguration.class))
                    .withBean(TaskService.class, () -> tasks)
                    .withBean(BlobService.class, () -> blobs)
                    .withPropertyValues("nuxeo.tmp.dir=" + temporary).run(context -> {
                        assertThat(context).hasNotFailed();
                        verifyNoInteractions(tasks, blobs);
                        var services = context.getBean(BlobStoreServices.class);
                        assertThat(services.temporaryDirectory()).isEqualTo(temporary);
                        assertThat(temporary).isDirectory();
                        assertThat(services.blobs().get()).isSameAs(blobs);
                        services.digestRequests().accept("provider", "key");
                        verify(tasks).submitTask(argThat(task -> task instanceof ComputeDigestTask digest
                                && "provider".equals(digest.getBlobProviderId()) && "key".equals(digest.getKey())));
                    });
    }

    @Test
    void compatibilityStoresUseInjectedOwnersAndSubmitTheSameTypedDigestPayload(@TempDir Path directory) {
        var blobs = mock(BlobService.class);
        var tasks = mock(TaskService.class);
        try (var framework = mockStatic(Framework.class)) {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                            BlobStoreServicesAutoConfiguration.class))
                    .withBean(BlobService.class, () -> blobs)
                    .withBean(TaskService.class, () -> tasks)
                    .withPropertyValues("openarch.runtime.mode=legacy", "nuxeo.tmp.dir=" + directory).run(context -> {
                        assertThat(context).hasNotFailed();
                        framework.verifyNoInteractions();
                        verifyNoInteractions(tasks);
                        var services = context.getBean(BlobStoreServices.class);
                        assertThat(services.blobs().get()).isSameAs(blobs);
                        assertThat(services.temporaryDirectory()).isEqualTo(directory);
                        services.digestRequests().accept("provider", "key");
                        verify(tasks).submitTask(argThat(task -> task instanceof ComputeDigestTask digest
                                && "provider".equals(digest.getBlobProviderId()) && "key".equals(digest.getKey())));
                        framework.verifyNoInteractions();
                    });
        }
    }

    @Test
    void taskAcquisitionIsDeferredAndMissingOwnersFailOnSubmission(@TempDir Path directory) {
        new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .withConfiguration(AutoConfigurations.of(KeyValueAutoConfiguration.class,
                        BlobStoreServicesAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=legacy", "nuxeo.tmp.dir=" + directory)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                            context.getBean(BlobStoreServices.class).digestRequests().accept("provider", "key"))
                            .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
                });
    }
}
