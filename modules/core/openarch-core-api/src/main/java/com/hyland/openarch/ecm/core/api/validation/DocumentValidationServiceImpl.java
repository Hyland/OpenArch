/*
 * (C) Copyright 2014-2026 Hyland (https://www.hyland.com/).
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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.ecm.core.api.BaseValuesVisitor;
import com.hyland.openarch.ecm.core.api.DocumentModel;
import com.hyland.openarch.ecm.core.api.ValuesVisitor;
import com.hyland.openarch.ecm.core.api.validation.ConstraintViolation.PathNode;
import com.hyland.openarch.ecm.core.schema.types.Field;
import com.hyland.openarch.ecm.core.schema.types.constraints.Constraint;
import com.hyland.openarch.ecm.core.schema.validation.violations.ValidationViolation;
import com.hyland.openarch.runtime.api.Framework;

public class DocumentValidationServiceImpl implements DocumentValidationService {

    protected static final String XP = "activations";

    private Map<String, Boolean> validationActivations;

    private final Map<String, Boolean> configuredActivations;

    public DocumentValidationServiceImpl() {
        configuredActivations = null;
    }

    public DocumentValidationServiceImpl(Collection<ValidationActivation> activations) {
        var byContext = new HashMap<String, Boolean>();
        for (ValidationActivation activation : activations) {
            if (byContext.putIfAbsent(activation.context(), activation.activated()) != null) {
                throw new IllegalArgumentException("Duplicate validation context: " + activation.context());
            }
        }
        configuredActivations = Collections.unmodifiableMap(byContext);
    }

    public void start() {
        if (configuredActivations != null) {
            validationActivations = configuredActivations;
            return;
        }
        MapRegistry registry = Framework.getRuntime().getComponentManager()
                                       .<MapRegistry> getExtensionPointRegistry(
                                               "com.hyland.openarch.ecm.core.api.DocumentValidationService", XP)
                                       .orElseThrow(() -> new IllegalStateException("No validation activation registry"));
        validationActivations = registry.<DocumentValidationDescriptor> getContributionValues()
                                    .stream()
                                    .collect(Collectors.toMap(DocumentValidationDescriptor::getContext,
                                            DocumentValidationDescriptor::isActivated));
    }

    public void stop() {
        validationActivations = null;
    }

    @Override
    public boolean isActivated(String context, Map<String, Serializable> contextMap) {
        if (contextMap != null) {
            Forcing flag = (Forcing) contextMap.get(DocumentValidationService.CTX_MAP_KEY);
            if (flag != null) {
                switch (flag) {
                case TURN_ON:
                    return true;
                case TURN_OFF:
                    return false;
                case USUAL:
                    break;
                }
            }
        }
        Boolean activated = validationActivations.get(context);
        if (activated == null) {
            return false;
        } else {
            return activated;
        }
    }

    @Override
    public ValuesVisitor getValidationVisitor(List<ValidationViolation> violations) {
        return new ValidationVisitor(violations);
    }

    // used only in tests
    @Override
    public DocumentValidationReport validate(DocumentModel document) {
        List<ValidationViolation> violations = new ArrayList<>();
        ValuesVisitor visitor = new ValidationVisitor(violations);
        document.visitFields(visitor);
        return new DocumentValidationReport(violations);
    }

    public static class ValidationVisitor extends BaseValuesVisitor {

        protected final List<ValidationViolation> violations;

        public ValidationVisitor(List<ValidationViolation> violations) {
            this.violations = violations;
        }

        @Override
        public boolean visitActualBlobs() {
            return false; // we want blobs to be expanded as a complex field
        }

        private List<PathNode> getPathNodeList() {
            List<PathNode> list = new ArrayList<>();
            int size = xpath.size();
            for (int i = 0 ; i < size; i++) {
                Field field = (Field) xpath.get(i);
                PathNode pathNode;
                if (i < size - 1 && xpath.get(i + 1) instanceof Integer index) {
                    i++;
                    pathNode = new PathNode(field, index);
                } else {
                    pathNode = new PathNode(field);
                }
                list.add(pathNode);
            }
            return list;
        }

        @Override
        public void value(Object value, Field field) {
            if (field == null) {
                return;
            }
            for (Constraint constraint : field.getConstraints()) {
                if (!constraint.validate(value)) {
                    violations.add(new ConstraintViolation(getPathNodeList(), constraint, value));
                }
            }
        }

        @Override
        public void list(List<Object> list, Field listField, Field elemField) {
            int i = 0;
            for (Object value : list) {
                startListElement(i++);
                value(value, elemField);
                endListElement();
            }
        }
    }

}
