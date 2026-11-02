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

import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.DELETE;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.WRITE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.config.Configurable;
import com.hyland.openarch.config.ConfigurationService;
import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.query.QueryParameters;
import com.hyland.openarch.ecm.core.query.sql.model.BooleanLiteral;
import com.hyland.openarch.ecm.core.schema.SchemaManager;
import com.hyland.openarch.ecm.core.schema.TypeService;
import com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation;
import com.hyland.openarch.ecm.core.security.config.ACLSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.config.ExternalUserRelationsSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.config.LockSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.config.RetentionSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.config.SecurityLevelSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.config.SecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.expr.ExpressionSecurityPolicyConfig;
import com.hyland.openarch.ecm.core.security.expr.UserAttributeExpressionSecurityPolicy;
import com.hyland.openarch.ecm.core.security.expr.UserAttributeExpressionSecurityPolicyConfig;
import com.hyland.openarch.runtime.api.Framework;

class NativeSecurityPolicyConstructionTest {

    @Test
    void constructsEveryBuiltinPolicyWithInjectedPermissionServices() {
        var services = services();
        Map<String, SecurityPolicyConfig> definitions = Map.of(
                "acl", new ACLSecurityPolicyConfig(),
                "lock", new LockSecurityPolicyConfig(),
                "retention", new RetentionSecurityPolicyConfig(),
                "level", new SecurityLevelSecurityPolicyConfig(null, Set.of("Doc"), Set.of(READ), "Level", "level"),
                "relations", new ExternalUserRelationsSecurityPolicyConfig(null, Set.of("Doc"), Set.of(READ),
                        "Relations", List.of("owner"), "relations"),
                "expression", new ExpressionSecurityPolicyConfig(null, Set.of("Doc"), Set.of(READ), null, "true"),
                "userAttributeExpression", new UserAttributeExpressionSecurityPolicyConfig());
        try (var legacy = mockStatic(Framework.class)) {
            definitions.forEach((name, configuration) -> {
                var violations = new ArrayList<ValidationViolation>();
                SecurityPolicy policy = configuration.newSecurityPolicy("repo", name, violations, services);
                assertThat(policy.getName()).isEqualTo(name);
                assertThat(policy.getConfig()).isSameAs(configuration);
                assertThat(violations).isEmpty();
                if (policy instanceof Configurable<?> configurable) {
                    assertThat(configurable.getConfigurationService()).isSameAs(services.configurations());
                }
            });
            legacy.verifyNoInteractions();
        }
    }

    @Test
    void resolvesTheCurrentSchemaThroughTheInjectedTypeServiceAtEvaluationTime() {
        var services = services();
        var schema = mock(SchemaManager.class);
        when(services.types().getSchemaManager("repo")).thenReturn(schema);
        var principal = mock(RepositoryPrincipal.class);
        when(principal.getUserAttributes()).thenReturn(Map.of(
                UserAttributeExpressionSecurityPolicy.SECURITY_EXPRESSION_ATTRIBUTE_NAME, "true"));
        try (var legacy = mockStatic(Framework.class)) {
            var policy = new UserAttributeExpressionSecurityPolicyConfig().newSecurityPolicy("repo",
                    "userAttributeExpression", new ArrayList<>(), services);
            assertThat(policy.getQueryClause(new QueryParameters(principal, 0, 0), Set.of()))
                    .isEqualTo(BooleanLiteral.LIT_TRUE);
            verify(services.types()).getSchemaManager("repo");
            legacy.verifyNoInteractions();
        }
    }

    private static SecurityPolicyServices services() {
        var security = mock(SecurityService.class);
        when(security.getAllPermissions()).thenReturn(Set.of(READ, WRITE, DELETE));
        when(security.getAllPermissionsContainedIn(anyString())).thenAnswer(invocation ->
                Set.of(invocation.<String> getArgument(0)));
        return new SecurityPolicyServices(security, mock(TypeService.class), mock(ConfigurationService.class),
                () -> mock(TaskService.class));
    }
}
