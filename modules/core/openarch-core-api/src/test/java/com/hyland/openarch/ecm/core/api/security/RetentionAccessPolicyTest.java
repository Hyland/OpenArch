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
package com.hyland.openarch.ecm.core.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;
import com.hyland.openarch.ecm.core.api.config.RetentionAccessPolicyAutoConfiguration;
import com.hyland.openarch.ecm.core.model.InternalSession;

class RetentionAccessPolicyTest {

    @Test
    void preservesGovernanceComplianceAndExplicitTestOverrideRulesWithoutRuntimeReads() {
        var principal = mock(RepositoryPrincipal.class);
        when(principal.isAdministrator()).thenReturn(true);
        assertThat(RetentionAccessPolicy.DEFAULT.canDeleteUndeletable(principal)).isFalse();
        when(principal.isMemberOf(SecurityConstants.RECORDS_CLEANER_GROUP)).thenReturn(true);
        assertThat(RetentionAccessPolicy.DEFAULT.canDeleteUndeletable(principal)).isTrue();
        assertThat(new RetentionAccessPolicy(false, true).canDeleteUndeletable(principal)).isFalse();
        assertThat(new RetentionAccessPolicy(true, true).canDeleteUndeletable(null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = { "native", "legacy" })
    void bindsTheExistingDeploymentPropertyNames(String mode) {
        new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(RetentionAccessPolicyAutoConfiguration.class))
                .withPropertyValues("openarch.runtime.mode=" + mode,
                        InternalSession.PROP_ALLOW_DELETE_UNDELETABLE_DOCUMENTS + "=true",
                        InternalSession.PROP_RETENTION_COMPLIANCE_MODE_ENABLED + "=true").run(context -> {
                            var policy = context.getBean(RetentionAccessPolicy.class);
                            assertThat(policy.allowDeleteUndeletableDocuments()).isTrue();
                            assertThat(policy.complianceEnabled()).isTrue();
                        });
    }
}
