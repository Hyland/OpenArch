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

import java.util.Objects;

import com.hyland.openarch.ecm.core.api.RepositoryPrincipal;

/** Deployment retention mode, separate from persisted per-document retention state. */
public record RetentionAccessPolicy(boolean allowDeleteUndeletableDocuments, boolean complianceEnabled) {

    public static final RetentionAccessPolicy DEFAULT = new RetentionAccessPolicy(false, false);

    public boolean canDeleteUndeletable(RepositoryPrincipal principal) {
        if (allowDeleteUndeletableDocuments) {
            return true;
        }
        Objects.requireNonNull(principal);
        return !complianceEnabled && principal.isMemberOf(SecurityConstants.RECORDS_CLEANER_GROUP);
    }
}
