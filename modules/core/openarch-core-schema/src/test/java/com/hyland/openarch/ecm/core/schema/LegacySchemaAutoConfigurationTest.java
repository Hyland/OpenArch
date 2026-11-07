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
package com.hyland.openarch.ecm.core.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.config.ConfigurationServiceImpl;
import com.hyland.openarch.ecm.core.schema.config.LegacySchemaAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.config.ObjectResolverAutoConfiguration;
import com.hyland.openarch.ecm.core.schema.types.resolver.DefaultObjectResolverService;

class LegacySchemaAutoConfigurationTest {

    @TempDir
    Path directory;

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LegacySchemaAutoConfiguration.class,
                    ObjectResolverAutoConfiguration.class))
            .withPropertyValues("openarch.runtime.mode=legacy")
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
            .withBean(ConfigurationService.class, ConfigurationServiceImpl::new);

    @Test
    void firstCompatibilityConsumerGetsAnInitializedSchemaAndRunnerDoesNotRestartIt() throws Exception {
        var resource = resource("""
                {"primaryTypes":{"SysContent":{}},"mixinTypes":{"Marker":{}}}
                """);
        var service = new AtomicReference<TypeServiceImpl>();
        runner.withBean(ContentModelResource.class, () -> resource).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getSourceApplicationContext().getBeanFactory().containsSingleton("legacyTypeService"))
                    .isFalse();
            var binding = context.getBean("legacyTypeServiceBinding", LegacyServiceBinding.class);
            service.set((TypeServiceImpl) binding.resolve());
            var bootstrap = service.get().getDefaultSchemaManager();
            assertThat(bootstrap.getMixin("Marker")).isNotNull();
            context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
            assertThat(context.getBean(TypeService.class)).isSameAs(service.get());
            assertThat(service.get().getDefaultSchemaManager()).isSameAs(bootstrap);
        });
        assertThat(service.get().getDefaultSchemaManager()).isNull();
    }

    @Test
    void applicationSchemaOverrideIsBoundWithoutACompatibilityStartupRunner() throws Exception {
        var resource = resource("""
                {"primaryTypes":{"SysContent":{}}}
                """);
        var supplied = new TypeServiceImpl(List.of(resource), new ConfigurationServiceImpl(),
                new DefaultObjectResolverService(List.of()));
        runner.withBean(TypeService.class, () -> supplied).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(TypeService.class).doesNotHaveBean(ApplicationRunner.class);
            assertThat(context.getBean("legacyTypeServiceBinding", LegacyServiceBinding.class).resolve())
                    .isSameAs(supplied);
        });
    }

    @Test
    void startupRunnerPropagatesInvalidBootstrapFailure() throws Exception {
        var resource = resource("{}");
        runner.withBean(ContentModelResource.class, () -> resource).run(context -> {
            assertThat(context).hasNotFailed();
            assertThatThrownBy(() -> context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments()))
                    .isInstanceOf(BeanCreationException.class)
                    .hasStackTraceContaining("the composed model must retain SysContent");
        });
    }

    private ContentModelResource resource(String model) throws Exception {
        return new ContentModelResource("test:model", Files.writeString(directory.resolve("model.json"), model)
                .toUri().toURL(), false);
    }
}
