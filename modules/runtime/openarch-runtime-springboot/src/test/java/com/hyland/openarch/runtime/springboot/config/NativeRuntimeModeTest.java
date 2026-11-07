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
package com.hyland.openarch.runtime.springboot.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.SharedMetricRegistries;
import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.api.login.PrincipalFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.core.env.StandardEnvironment;

class NativeRuntimeModeTest {

    @Test
    void defaultsToNativeMode() {
        applicationContextRunner().withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name).run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("openArchApplicationHealthIndicator");
                });
    }

    @Test
    void rejectsUnknownRuntimeMode() {
        applicationContextRunner().withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .withPropertyValues("openarch.runtime.mode=unknown")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseMessage("openarch.runtime.mode must be 'native' or 'legacy'"));
    }

    @Test
    void acceptsCaseInsensitiveNativeRuntimeMode() {
        applicationContextRunner().withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .withPropertyValues("openarch.runtime.mode=NATIVE")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean("openArchApplicationHealthIndicator");
                });
    }

    @Test
    void doesNotConfigureOrStartTheLegacyRuntimeByDefault() {
        applicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("openArchRuntimeApplication");
                    assertThat(context).doesNotHaveBean("springRuntimeServiceProvider");
                });
    }

    @Test
    void compatibilityAssemblyNoLongerStartsAnOsgiRuntime() {
        applicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.osgi",
                        "com.hyland.openarch.runtime.api.Framework", "com.hyland.openarch.runtime.model"))
                .withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withPropertyValues("openarch.runtime.mode=legacy")
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name).run(context -> {
                    assertThat(context).hasNotFailed().hasBean("openArchApplicationHealthIndicator")
                            .doesNotHaveBean("openArchRuntimeApplication")
                            .doesNotHaveBean("springRuntimeServiceProvider");
                });
    }

    @Test
    void nativeModeContextDoesNotRequireOsgiClasses() {
        applicationContextRunner()
                .withClassLoader(new FilteredClassLoader("org.osgi", "com.hyland.openarch.osgi"))
                .withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void nativeModeContextDoesNotRequireRuntimeApiPackage() {
        applicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .withUserConfiguration(OpenArchRuntimeSpringbootAutoConfiguration.class)
                .withBean(ApplicationAvailability.class, () -> mock(ApplicationAvailability.class))
                .withBean(PrincipalFactory.class, () -> name -> () -> name)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void nativeModeUsesContextOwnedMetricRegistry() {
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            applicationContextRunner().withUserConfiguration(Resilience4jDropwizardMetricsConfiguration.class)
                    .withPropertyValues("openarch.runtime.mode=native")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context.getBean(MetricRegistry.class)).isNotNull();
                    });
            shared.verifyNoInteractions();
        }
    }

    @Test
    void compatibilityModeUsesContextOwnedMetricRegistry() {
        try (var shared = mockStatic(SharedMetricRegistries.class)) {
            applicationContextRunner().withUserConfiguration(Resilience4jDropwizardMetricsConfiguration.class)
                    .withPropertyValues("openarch.runtime.mode=legacy")
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        assertThat(context).hasSingleBean(MetricRegistry.class);
                    });
            shared.verifyNoInteractions();
        }
    }

    private static ApplicationContextRunner applicationContextRunner() {
        return new ApplicationContextRunner().withInitializer(context -> {
            context.getEnvironment().getPropertySources()
                    .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
            context.getEnvironment().getPropertySources()
                    .remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        });
    }

    @Test
    void springRuntimeBridgeAndDuplicateLoginOwnerAreRetired() throws Exception {
        var sources = Path.of("src/main/java/com/hyland/openarch/runtime/springboot");
        assertThat(sources.resolve("framework/SpringRuntimeServiceProvider.java")).doesNotExist();
        assertThat(sources.resolve("config/LegacyRuntimeServicesConfiguration.java")).doesNotExist();
        assertThat(sources.resolve("config/LegacyLoginServiceAutoConfiguration.java")).doesNotExist();
        assertThat(Path.of("../openarch-common/src/main/java/com/hyland/openarch/common/spring/LegacyServiceBinding.java"))
                .doesNotExist();
        assertThat(Files.readString(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .doesNotContain("LegacyLoginServiceAutoConfiguration");
        var runtime = Path.of("../openarch-runtime/src/main");
        assertThat(runtime.resolve("resources/OSGI-INF/login-service.xml")).doesNotExist();
        assertThat(runtime.resolve("java/com/hyland/openarch/runtime/api/login/LegacyLoginServiceComponent.java"))
                .doesNotExist();
        assertThat(runtime.resolve("java/com/hyland/openarch/runtime/api/login/PrincipalFactoryDescriptor.java"))
                .doesNotExist();
    }
}
