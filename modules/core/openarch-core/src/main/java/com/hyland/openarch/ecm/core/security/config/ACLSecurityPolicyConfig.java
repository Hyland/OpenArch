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
package com.hyland.openarch.ecm.core.security.config;

import static com.hyland.openarch.ecm.core.api.security.SecurityConstants.EVERYTHING;

import java.util.List;
import java.util.Set;

import com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation;
import com.hyland.openarch.ecm.core.security.ACLSecurityPolicy;
import com.hyland.openarch.ecm.core.security.SecurityPolicyServices;

/**
 * Configuration for an ACL Security Policy.
 * The {@code "name"} of the policy ({@code "acl"}) is the key in the map of security policies.
 * The {@code "engineName"} value cannot be changed.
 * Json example:
 * <pre>
 *   {
 *     "engine": "acl"
 *   }
 * </pre>
 */
public class ACLSecurityPolicyConfig extends AbstractSecurityPolicyConfig {

    public ACLSecurityPolicyConfig() {
        super(ACLSecurityPolicy.ACL_ENGINE_NAME, null, null, Set.of(EVERYTHING), null);
    }

    @Override
    public SecurityPolicyConfig withProjectId(String projectId) {
        return this;
    }

    @Override
    public ACLSecurityPolicy newSecurityPolicy(String repositoryName, String name, List<ValidationViolation> violations) {
        return new ACLSecurityPolicy(repositoryName, name, this, violations);
    }

    @Override
    public ACLSecurityPolicy newSecurityPolicy(String repositoryName, String name, List<ValidationViolation> violations,
            SecurityPolicyServices services) {
        return new ACLSecurityPolicy(repositoryName, name, this, violations, services);
    }

}
