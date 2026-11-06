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
package com.hyland.openarch.ecm.core.api.validation;

import java.util.List;
import java.util.Map;
import java.io.Serializable;

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.LegacyCoreApiRuntimeServices;
import com.hyland.openarch.ecm.core.api.ValuesVisitor;
import com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation;

/** Resolves validation activation contributions for the legacy XML service wrapper. */
final class LegacyDocumentValidationService implements DocumentValidationService {

    private static final String COMPONENT_NAME =
            "com.hyland.openarch.ecm.core.api.DocumentValidationService";

    private static final String XP = "activations";

    private volatile DocumentValidationServiceImpl delegate = new DocumentValidationServiceImpl(List.of());

    public void start() {
        MapRegistry registry = LegacyCoreApiRuntimeServices.extensionPointRegistry(COMPONENT_NAME, XP)
                .orElseThrow(() -> new IllegalStateException("No validation activation registry"));
        List<ValidationActivation> activations = registry.<DocumentValidationDescriptor> getContributionValues()
                .stream()
                .map(descriptor -> new ValidationActivation(descriptor.getContext(), descriptor.isActivated()))
                .toList();
        delegate = new DocumentValidationServiceImpl(activations);
    }

    public void stop() {
        delegate = new DocumentValidationServiceImpl(List.of());
    }

    @Override
    public boolean isActivated(String context, Map<String, Serializable> contextMap) {
        return delegate.isActivated(context, contextMap);
    }

    @Override
    public ValuesVisitor getValidationVisitor(List<ValidationViolation> violations) {
        return delegate.getValidationVisitor(violations);
    }

    @Override
    public DocumentValidationReport validate(DocumentModel document) {
        return delegate.validate(document);
    }
}
