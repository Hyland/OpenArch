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
package com.hyland.openarch.ecm.core.event.impl;

import org.w3c.dom.Element;

import com.hyland.openarch.common.xmap.Context;
import com.hyland.openarch.common.xmap.XAnnotatedObject;
import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.runtime.RuntimeMessage;
import com.hyland.openarch.runtime.RuntimeMessage.Level;
import com.hyland.openarch.runtime.RuntimeMessage.Source;
import com.hyland.openarch.ecm.core.event.LegacyEventRuntimeServices;

/** Legacy XML composition/instantiation adapter for the ordinary listener catalog. */
public class EventListenerRegistry extends MapRegistry {

    private final EventListenerList listeners = new EventListenerList();

    @Override
    public void initialize() {
        super.initialize();
        listeners.setDefinitions(contributions.values().stream().map(EventListenerDescriptor.class::cast).toList(),
                disabled);
    }

    public EventListenerList getListeners() {
        checkInitialized();
        return listeners;
    }

    @Override
    protected String computeId(Context context, XAnnotatedObject object, Element element) {
        String name = ((EventListenerDescriptor) object.newInstance(context, element)).getName();
        return name == null ? DEFAULT_KEY : name;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected <T> T doRegister(Context context, XAnnotatedObject object, Element element, String extensionId) {
        EventListenerDescriptor descriptor = super.doRegister(context, object, element, extensionId);
        if (descriptor != null) {
            try {
                descriptor.initListener(context);
            } catch (RuntimeException e) {
                String message = String.format(
                        "Failed to register event listener in component '%s': error initializing event listener '%s' (%s)",
                        extensionId, descriptor.getName(), e.toString());
                LegacyEventRuntimeServices.addMessage(
                        new RuntimeMessage(Level.ERROR, message, Source.EXTENSION, extensionId));
            }
        }
        return (T) descriptor;
    }
}
