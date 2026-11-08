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
package com.hyland.openarch.runtime.services.event;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * @author <a href="mailto:bs@nuxeo.com">Bogdan Stefanescu</a>
 */
public class EventService {

    public static final String NAME = "com.hyland.openarch.runtime.EventService";

    private static final Logger log = LogManager.getLogger(EventService.class);

    protected final Map<String, List<EventListener>> topics;

    /** map for listeners registered programmatically . */
    protected final Map<String, List<EventListener>> programmaticTopics = new ConcurrentHashMap<>();

    public EventService() {
        this(List.of());
    }

    public EventService(List<ListenerRegistration> listeners) {
        topics = new HashMap<>();
        for (ListenerRegistration descriptor : listeners) {
            for (String topic : descriptor.topics()) {
                topics.computeIfAbsent(topic, k -> new CopyOnWriteArrayList<>()).add(descriptor.listener());
            }
        }
    }

    public void sendEvent(Event event) {
        String topic = event.getTopic();
        List<EventListener> list = topics.get(topic);
        List<EventListener> plist = programmaticTopics.get(topic);
        if (list == null && plist == null) {
            if (log.isTraceEnabled()) {
                log.trace("No listener for event topic {}", topic);
            }
        } else {
            sendEvent(list, event);
            sendEvent(plist, event);
        }
    }

    public void addListener(String topic, EventListener listener) {
        programmaticTopics.compute(topic, (key, list) -> {
            if (list == null) {
                list = new CopyOnWriteArrayList<>();
            }
            list.add(Objects.requireNonNull(listener));
            return list;
        });
    }

    public void removeListener(String topic, EventListener listener) {
        programmaticTopics.computeIfPresent(topic, (key, list) -> {
            list.remove(listener);
            return list.isEmpty() ? null : list;
        });
    }

    private static void sendEvent(List<EventListener> list, Event event) {
        if (list == null) {
            return;
        }
        list.forEach(listener -> listener.handleEvent(event));
    }

}
