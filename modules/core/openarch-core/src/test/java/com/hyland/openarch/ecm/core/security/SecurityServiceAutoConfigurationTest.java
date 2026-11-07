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
package com.hyland.openarch.ecm.core.security;

import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.CREATE_CHILD;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.CREATE_VERSION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE_CHILD;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYTHING;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.MANAGE_LOCK;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.MANAGE_RETENTION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.MANAGE_SECURITY;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_VERSION;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ_WRITE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE_VERSION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.config.Configurable;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.config.ConfigurationServiceImpl;
import com.hyland.openarch.config.spring.ConfigurationPersistenceAutoConfiguration;
import com.hyland.openarch.common.spring.LegacyServiceBinding;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.security.config.ExternalUserRelationsSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.config.SecurityServiceAutoConfiguration;
import com.hyland.openarch.ecm.core.security.expr.ExpressionSecurityPolicyConfig;

class SecurityServiceAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api.Framework"))
            .withConfiguration(AutoConfigurations.of(SecurityServiceAutoConfiguration.class,
                    ConfigurationPersistenceAutoConfiguration.class))
            .withBean(TypeService.class, () -> mock(TypeService.class));

    @Test
    void nativeSecurityServiceBootsWithoutTheRuntimeApiPackage() {
        runner.withClassLoader(new FilteredClassLoader("com.hyland.openarch.runtime.api"))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(SecurityService.class);
                    assertThat(context.getBean(SecurityService.class).getAllPermissions()).contains(READ, WRITE);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void preservesTheExactCommunityPermissionHierarchyWithoutLegacyLookups(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode).run(context -> {
            var service = context.getBean(SecurityService.class);
            assertThat(service.getAllPermissions()).containsExactlyInAnyOrder(CREATE_CHILD, CREATE_VERSION,
                    DELETE, DELETE_CHILD, MANAGE_LOCK, MANAGE_RETENTION, MANAGE_SECURITY, READ, READ_VERSION,
                    READ_WRITE, WRITE, WRITE_VERSION).doesNotContain(EVERYTHING);
            assertThat(service.getAllPermissionsContainedIn(READ_WRITE)).containsExactlyInAnyOrder(
                    CREATE_CHILD, CREATE_VERSION, DELETE, DELETE_CHILD, READ, READ_VERSION, WRITE, WRITE_VERSION,
                    READ_WRITE);
            assertThat(service.getAllPermissionsContaining(READ)).containsExactlyInAnyOrder(
                    READ, READ_WRITE, EVERYTHING);
            assertThat(service.getSecurityPolicyService("repo").getSecurityPolicies())
                    .extracting(SecurityPolicy::getName).containsExactly("acl", "lock", "retention",
                            "userAttributeExpression");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void supportsExplicitDefaultReplacementAndNewPermissionDefinitions(String mode) {
        runner.withPropertyValues("openarch.runtime.mode=" + mode)
              .withBean("custom", PermissionConfiguration.class, () -> new PermissionConfiguration("Custom"))
              .withBean("readOverride", PermissionConfiguration.class,
                      () -> new PermissionConfiguration(READ, List.of("Custom"))).run(context -> {
                  var service = context.getBean(SecurityService.class);
                  assertThat(service.getAllPermissionsContaining("Custom")).contains(READ, READ_WRITE, EVERYTHING);
                  assertThat(service.getAllPermissionsContainedIn(READ)).containsExactlyInAnyOrder(READ, "Custom");
              });
    }

    @Test
    void rejectsDuplicateNativePermissions() {
        runner.withBean("first", PermissionConfiguration.class, () -> new PermissionConfiguration("Duplicate"))
              .withBean("second", PermissionConfiguration.class, () -> new PermissionConfiguration("Duplicate"))
              .run(context -> {
                  assertThat(context).hasFailed();
                  assertThat(context.getStartupFailure()).hasStackTraceContaining("Duplicate permission: Duplicate");
              });
    }

    @Test
    void rejectsUnknownIncludedPermissionsInsteadOfDroppingThem() {
        runner.withBean(PermissionConfiguration.class,
                () -> new PermissionConfiguration("Custom", List.of("Missing"))).run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining(
                            "Permission(s) [Missing] included by 'Custom' are unknown");
                });
    }

    @Test
    void preservesInjectedDependenciesAcrossPersistedUpdatesAndRepositoryIsolation() {
        runner.run(context -> {
            var service = context.getBean(SecurityServiceImpl.class);
            var configuration = new ExpressionSecurityPolicyConfig(null, Set.of("Doc"), Set.of(READ), null, "true");
            service.setSecurityPolicies("repo", Map.of("custom", configuration));
            assertThat(service.getSecurityPolicyService("repo").getSecurityPolicyConfigMap()).containsKey("custom");
            assertThat(service.getSecurityPolicyService("other").getSecurityPolicyConfigMap()).doesNotContainKey("custom");
            var snapshot = service.getSecurityPoliciesWithVersion("repo");
            assertThat(snapshot.policies().getSecurityPolicyConfigMap()).containsKey("custom");
            assertThat(snapshot.policies().getSecurityPolicies()).allSatisfy(policy -> {
                assertThat(policy.getRepositoryName()).isEqualTo("repo");
            });
            var violations = new ArrayList<com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation>();
            snapshot.policies().applyUpdate(Map.of("next", configuration), "project", violations);
            assertThat(violations).isEmpty();
        });
    }

    @Test
    void unregistersNestedConfigurablePoliciesWhenTheContextCloses() {
        var configuration = new TrackingConfigurationService();
        runner.withBean(ConfigurationService.class, () -> configuration).run(context -> {
            var service = context.getBean(SecurityServiceImpl.class);
            service.setSecurityPolicies("repo", Map.of("relations",
                    new ExternalUserRelationsSecurityPolicyConfig(null, Set.of("Doc"), Set.of(READ),
                            "Relations", List.of("owner"), "relations")));
            assertThat(configuration.registered).contains("security", "externaluserrelations-relations");
        });
        assertThat(configuration.registered).isEmpty();
    }

    @Test
    void backsOffForApplicationSecurityServices() {
        var supplied = mock(SecurityService.class);
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(SecurityServiceAutoConfiguration.class))
                                     .withBean(SecurityService.class, () -> supplied).run(context -> {
                                         assertThat(context).hasSingleBean(SecurityService.class);
                                         assertThat(context.getBean(SecurityService.class)).isSameAs(supplied);
                                     });
    }

    @Test
    void compatibilityBindingAndStartupRetainSpringLifecycleOwnership() {
        var configuration = new TrackingConfigurationService();
        runner.withPropertyValues("openarch.runtime.mode=legacy")
              .withBean(ConfigurationService.class, () -> configuration).run(context -> {
                  assertThat(context).hasNotFailed();
                  assertThat(configuration.registered).isEmpty();
                  assertThat(context.getBeanFactory().containsSingleton("legacySecurityService")).isFalse();
                  var binding = (LegacyServiceBinding<?>) context.getBean("legacySecurityServiceBinding");
                  assertThat(binding.serviceType()).isEqualTo(SecurityService.class);
                  assertThat(configuration.registered).isEmpty();
                  var service = (SecurityService) binding.resolve();
                  assertThat(service.getAllPermissions()).contains(READ, WRITE);
                  assertThat(configuration.registered).containsExactly("security");
                  context.getBean("legacySecurityStartup", ApplicationRunner.class).run(null);
                  assertThat(binding.resolve()).isSameAs(service);
                  assertThat(context.getBean(SecurityService.class)).isSameAs(service);
              });
        assertThat(configuration.registered).isEmpty();
    }

    @Test
    void compatibilityBindingsRespectApplicationOverridesWithoutStartingTheDefault() {
        var supplied = mock(SecurityService.class);
        new ApplicationContextRunner().withPropertyValues("openarch.runtime.mode=legacy")
                .withConfiguration(AutoConfigurations.of(SecurityServiceAutoConfiguration.class))
                .withBean(SecurityService.class, () -> supplied).run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(SecurityService.class);
                    assertThat(context).doesNotHaveBean("legacySecurityService").doesNotHaveBean("legacySecurityStartup");
                    var binding = (LegacyServiceBinding<?>) context.getBean("legacySecurityServiceBinding");
                    assertThat(binding.resolve()).isSameAs(supplied);
                });
    }

    static class TrackingConfigurationService extends ConfigurationServiceImpl {
        final Set<String> registered = new java.util.HashSet<>();

        @Override
        public void registerConfigurable(Configurable<?> configurable) {
            registered.add(configurable.getConfigurableConfigName());
            super.registerConfigurable(configurable);
        }

        @Override
        public void unregisterConfigurable(Configurable<?> configurable) {
            registered.remove(configurable.getConfigurableConfigName());
            super.unregisterConfigurable(configurable);
        }
    }
}
