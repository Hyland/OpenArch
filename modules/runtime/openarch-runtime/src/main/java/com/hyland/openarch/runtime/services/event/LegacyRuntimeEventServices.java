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
package com.hyland.openarch.runtime.services.event;

import com.hyland.openarch.runtime.api.Framework;

/** Provides event-service lookup for legacy runtime event producers and listeners. */
public final class LegacyRuntimeEventServices {

    private LegacyRuntimeEventServices() {
    }

    public static EventService eventService() {
        return Framework.getService(EventService.class);
    }

    public static void send(Event event) {
        eventService().sendEvent(event);
    }

    public static void addListener(String topic, EventListener listener) {
        eventService().addListener(topic, listener);
    }

    public static void removeListener(String topic, EventListener listener) {
        eventService().removeListener(topic, listener);
    }
}
