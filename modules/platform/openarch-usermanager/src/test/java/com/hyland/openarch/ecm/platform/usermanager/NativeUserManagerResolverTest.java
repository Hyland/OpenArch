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
package com.hyland.openarch.ecm.platform.usermanager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.RepositoryGroup;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.SystemPrincipal;
import com.hyland.openarch.ecm.core.schema.types.resolver.DefaultObjectResolverService;
import com.hyland.openarch.ecm.core.schema.types.resolver.ObjectResolverFactory;
import com.hyland.openarch.ecm.platform.usermanager.config.UserManagerResolverAutoConfiguration;
import com.hyland.openarch.ecm.platform.usermanager.config.LegacyUserManagerBindingAutoConfiguration;

class NativeUserManagerResolverTest {

    @Test
    void moduleDiscoversSharedResolverAndExplicitCompatibilityBindings() throws Exception {
        assertThat(Files.readAllLines(Path.of(
                "src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")))
                .containsExactly(UserManagerResolverAutoConfiguration.class.getName(),
                        LegacyUserManagerBindingAutoConfiguration.class.getName());
        runner().withPropertyValues("openarch.runtime.mode=legacy").run(context ->
                assertThat(context).hasNotFailed().hasSingleBean(ObjectResolverFactory.class)
                        .doesNotHaveBean(UserManager.class));
    }

    @Test
    void factoriesDeferManagerAcquisitionAndPreserveSystemReferences() {
        runner().run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(UserManager.class);
            var resolver = resolver(context.getBean(ObjectResolverFactory.class), Map.of());
            assertThat(resolver.getManagedClasses()).containsExactly(RepositoryPrincipal.class, RepositoryGroup.class);
            assertThat(resolver.fetch("system")).isInstanceOf(SystemPrincipal.class);
            assertThat(resolver.fetch(RepositoryPrincipal.PREFIX + "system")).isInstanceOf(SystemPrincipal.class);
            assertThatThrownBy(() -> resolver.fetch("missing-user"))
                    .isInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
        });
    }

    @Test
    void equallyNamedResolversRetainTheirOwnManagerAndUserGroupSemantics() {
        var firstManager = mock(UserManager.class);
        var secondManager = mock(UserManager.class);
        var firstPrincipal = new RepositoryPrincipalImpl("alice");
        var secondPrincipal = new RepositoryPrincipalImpl("alice");
        var group = new RepositoryGroupImpl("team", "Team");
        when(firstManager.getPrincipal("alice")).thenReturn(firstPrincipal);
        when(secondManager.getPrincipal("alice")).thenReturn(secondPrincipal);
        when(firstManager.getGroup("team")).thenReturn(group);
        runner().withBean(UserManager.class, () -> firstManager).run(first ->
                runner().withBean(UserManager.class, () -> secondManager).run(second -> {
                    assertThat(first).hasNotFailed();
                    assertThat(second).hasNotFailed();
                    var firstResolver = resolver(first.getBean(ObjectResolverFactory.class), Map.of());
                    var secondResolver = resolver(second.getBean(ObjectResolverFactory.class), Map.of());
                    assertThat(firstResolver.fetch("alice")).isSameAs(firstPrincipal);
                    assertThat(secondResolver.fetch("alice")).isSameAs(secondPrincipal);
                    assertThat(firstResolver.fetch(RepositoryGroup.PREFIX + "team")).isSameAs(group);
                    assertThat(firstResolver.getReference(firstPrincipal))
                            .isEqualTo(RepositoryPrincipal.PREFIX + "alice");
                    assertThat(firstResolver.getReference(group)).isEqualTo(RepositoryGroup.PREFIX + "team");
                    var groupsOnly = resolver(first.getBean(ObjectResolverFactory.class), Map.of("type", "group"));
                    assertThat(groupsOnly.getManagedClasses()).containsExactly(RepositoryGroup.class);
                    assertThat(groupsOnly.fetch("team")).isSameAs(group);
                    assertThat(groupsOnly.getReference(firstPrincipal)).isNull();
                }));
    }

    private UserManagerResolver resolver(ObjectResolverFactory factory, Map<String, String> parameters) {
        return (UserManagerResolver) new DefaultObjectResolverService(List.of(factory))
                .getResolver("userManagerResolver", parameters);
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
                .withConfiguration(AutoConfigurations.of(UserManagerResolverAutoConfiguration.class));
    }
}
