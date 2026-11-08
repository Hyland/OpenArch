/*
 * (C) Copyright 2006-2026 Hyland (https://www.hyland.com/).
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

import java.util.Collections;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.hyland.openarch.ecm.core.event.EventListener;
import com.hyland.openarch.ecm.core.event.PostCommitEventListener;

/**
 * Utility class used to manage event listeners descriptors.
 *
 * @author Thierry Delprat
 */
public class EventListenerList {

    private static final Logger log = LogManager.getLogger(EventListenerList.class);

    /**
     * Descriptors registered programmatically, see CapturingEventListener in tests.
     *
     * @since 11.5
     */
    protected final List<EventListenerRegistration> programmaticDescriptors = new CopyOnWriteArrayList<>();

    protected final List<EventListenerRegistration> inlineListenersDescriptors = new CopyOnWriteArrayList<>();

    protected final List<EventListenerRegistration> syncPostCommitListenersDescriptors = new CopyOnWriteArrayList<>();

    private Map<String, EventListenerRegistration> contributions = Map.of();

    private final Set<String> disabled = ConcurrentHashMap.newKeySet();

    public EventListenerList() {
    }

    public EventListenerList(Collection<EventListenerRegistration> descriptors) {
        setDefinitions(descriptors, Set.of());
    }

    void setDefinitions(Collection<EventListenerRegistration> descriptors, Set<String> disabledNames) {
        var definitions = new LinkedHashMap<String, EventListenerRegistration>();
        for (EventListenerRegistration descriptor : descriptors) {
            String name = descriptor.getName();
            if (definitions.putIfAbsent(name == null ? "null" : name, descriptor) != null) {
                throw new IllegalArgumentException("Duplicate event listener: " + name);
            }
        }
        contributions = Collections.unmodifiableMap(definitions);
        disabled.clear();
        disabled.addAll(disabledNames);
        initCache();
    }

    public Optional<EventListenerRegistration> getContribution(String name) {
        String key = name == null ? "null" : name;
        return disabled.contains(key) ? Optional.empty() : Optional.ofNullable(contributions.get(key));
    }

    public void setListenerEnabledFlag(String listenerName, boolean enabled) {
        EventListenerRegistration desc = contributions.get(listenerName);
        if (desc == null) {
            return;
        }
        if (enabled) {
            if (disabled.remove(listenerName)) {
                log.debug("Enabled listener {}", listenerName);
            }
        } else if (!disabled.contains(listenerName)) {
            disabled.add(listenerName);
            log.debug("Disabled listener {}", listenerName);
        }
        initCache();
    }

    public void add(EventListenerRegistration descriptor) {
        programmaticDescriptors.add(descriptor);
        updateOnAdd(descriptor);
    }

    public void removeDescriptor(EventListenerRegistration descriptor) {
        programmaticDescriptors.remove(descriptor);
        updateOnRemove(descriptor);
    }

    protected void initCache() {
        inlineListenersDescriptors.clear();
        syncPostCommitListenersDescriptors.clear();
        contributions.forEach((name, descriptor) -> {
            if (!disabled.contains(name)) {
                updateOnAdd(descriptor);
            }
        });
        programmaticDescriptors.forEach(this::updateOnAdd);
    }

    protected void updateOnAdd(EventListenerRegistration descriptor) {
        if (descriptor == null || !descriptor.isEnabled()) {
            return;
        }
        if (descriptor.asPostCommitListener() != null) {
            syncPostCommitListenersDescriptors.add(descriptor);
            Collections.sort(syncPostCommitListenersDescriptors, new EventListenerRegistrationComparator());
        } else {
            inlineListenersDescriptors.add(descriptor);
            Collections.sort(inlineListenersDescriptors, new EventListenerRegistrationComparator());
        }
    }

    protected void updateOnRemove(EventListenerRegistration descriptor) {
        if (descriptor == null) {
            return;
        }
        if (descriptor.asPostCommitListener() != null) {
            syncPostCommitListenersDescriptors.remove(descriptor);
        } else {
            inlineListenersDescriptors.remove(descriptor);
        }
    }

    public List<EventListener> getInLineListeners() {
        return getInlineListenersDescriptors().stream()
                                              .map(EventListenerRegistration::asEventListener)
                                              .toList();
    }

    public List<PostCommitEventListener> getSyncPostCommitListeners() {
        return getSyncPostCommitListenersDescriptors().stream()
                                                      .map(EventListenerRegistration::asPostCommitListener)
                                                      .toList();
    }

    public List<EventListenerRegistration> getInlineListenersDescriptors() {
        return Collections.unmodifiableList(inlineListenersDescriptors);
    }

    public List<EventListenerRegistration> getSyncPostCommitListenersDescriptors() {
        return Collections.unmodifiableList(syncPostCommitListenersDescriptors);
    }

}
