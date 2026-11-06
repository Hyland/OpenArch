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
package com.hyland.openarch.ecm.core.api.validation.config;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import com.hyland.openarch.ecm.core.api.validation.DocumentValidationService;
import com.hyland.openarch.ecm.core.api.validation.DocumentValidationServiceImpl;
import com.hyland.openarch.ecm.core.api.validation.ValidationActivation;

@AutoConfiguration
public class DocumentValidationAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(DocumentValidationService.class)
    public DocumentValidationServiceImpl documentValidationService(ObjectProvider<ValidationActivation> activations) {
        return new DocumentValidationServiceImpl(activationsWithDefaults(activations.stream().toList()));
    }

    static List<ValidationActivation> activationsWithDefaults(List<ValidationActivation> contributions) {
        var merged = new LinkedHashMap<String, ValidationActivation>();
        merged.put(DocumentValidationService.CTX_CREATEDOC,
                new ValidationActivation(DocumentValidationService.CTX_CREATEDOC, true));
        merged.put(DocumentValidationService.CTX_SAVEDOC,
                new ValidationActivation(DocumentValidationService.CTX_SAVEDOC, true));

        Set<String> contributedContexts = new HashSet<>();
        for (ValidationActivation activation : contributions) {
            if (!contributedContexts.add(activation.context())) {
                throw new IllegalArgumentException("Duplicate validation context: " + activation.context());
            }
            merged.put(activation.context(), activation);
        }
        return List.copyOf(merged.values());
    }
}
