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
package com.hyland.openarch.runtime.cluster.config;

import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("repository.clustering")
@Validated
public record ClusterNodeProperties(@DefaultValue("false") boolean enabled,
        @DefaultValue("") @Pattern(regexp = "[^:]*") String id) {

    // Preserve blank-as-disabled XML semantics without changing the primitive accessor.
    @ConstructorBinding
    public ClusterNodeProperties(@DefaultValue("false") Boolean enabled, @DefaultValue("") String id) {
        this(Boolean.TRUE.equals(enabled), id);
    }
}
