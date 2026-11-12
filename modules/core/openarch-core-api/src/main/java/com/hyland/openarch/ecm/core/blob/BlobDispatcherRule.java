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
package com.hyland.openarch.ecm.core.blob;

import static org.apache.commons.lang3.StringUtils.isBlank;

/**
 * A dispatcher contribution; bean ordering determines first-match precedence.
 *
 * @param useRepositoryNameAsDefault retain repository-name fallback unless another rule selects shared default routing
 */
public record BlobDispatcherRule(String condition, String providerId, boolean useRepositoryNameAsDefault) {

    public BlobDispatcherRule(String condition, String providerId) {
        this(condition, providerId, false);
    }

    public BlobDispatcherRule {
        if (isBlank(condition) || isBlank(providerId)) {
            throw new IllegalArgumentException("Blob dispatch condition and provider id must be nonblank");
        }
    }
}
