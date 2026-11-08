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
package com.hyland.openarch.runtime;

import org.junit.jupiter.api.Test;
import com.hyland.openarch.runtime.services.event.Event;
import com.hyland.openarch.runtime.services.event.EventService;
import com.hyland.openarch.runtime.services.event.ListenerRegistration;
import java.util.List;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * @author <a href="mailto:bs@nuxeo.com">Bogdan Stefanescu</a>
 */
public class TestEventService {

    @Test
    public void testSend() {
        var received = new ArrayList<Event>();
        var eventService = new EventService(List.of(
                new ListenerRegistration(List.of("repository", "schema"), received::add)));
        Event event = new Event("repository", "theId", this, null);
        eventService.sendEvent(event);
        assertEquals(List.of(event), received);
    }

    @Test
    void listenersRetainOrderingAndFailuresAreNotSuppressed() {
        var received = new ArrayList<String>();
        var events = new EventService(List.of(
                new ListenerRegistration(List.of("topic"), event -> received.add("configured"))));
        events.addListener("topic", event -> received.add("programmatic"));
        events.sendEvent(new Event("topic", "test", this, null));
        assertEquals(List.of("configured", "programmatic"), received);
        events.addListener("topic", event -> {
            throw new IllegalStateException("listener failed");
        });
        var failure = assertThrows(IllegalStateException.class,
                () -> events.sendEvent(new Event("topic", "test", this, null)));
        assertEquals("listener failed", failure.getMessage());
    }
}
