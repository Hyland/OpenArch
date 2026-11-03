/*
 * (C) Copyright 2024-2026 Hyland (https://www.hyland.com/).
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.READ;
import static com.hyland.openarch.ecm.core.schema.TypeConstants.SYS_FILE;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation;
import com.hyland.openarch.ecm.core.security.config.SecurityLevelSecurityPolicyConfig;

@SpringJUnitConfig(NativeSecurityPolicyTestConfiguration.class)
public class SecurityLevelSecurityPolicyTest {

    private static final String REPO_ID = "test";

    private static final String PROJECT_ID = null;

    private static final Set<String> CONTENT_TYPES = Set.of(SYS_FILE);

    private static final Set<String> PERMISSIONS = Set.of(READ);

    private static final String POLICY_NAME = "policy";

    @Autowired
    private SecurityPolicyServices services;

    private final List<ValidationViolation> violations = new ArrayList<>();

    private void build(Set<String> contentTypes, Set<String> permissions, String mixin, String userAttribute) {
        new SecurityPolicyServiceImpl(services, REPO_ID, Map.of(POLICY_NAME,
                new SecurityLevelSecurityPolicyConfig(PROJECT_ID, contentTypes, permissions, mixin, userAttribute)), violations);
    }

    @Disabled("HXCS-6020 Cannot be checked at config time, the content model may not be ready yet")
    @Test
    public void build_tooManyBusinessProperties() {
        build(CONTENT_TYPES, PERMISSIONS, "tooManyBusinessProperties", "userAttribute");

        assertEquals(1, violations.size());
        assertEquals("The mixin \"tooManyBusinessProperties\" on security policy \"policy\" "
                        + "should only bring in one security property",
                violations.get(0).getMessage(null));
    }
}
