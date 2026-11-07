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
package com.hyland.openarch.ecm.core.event;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;

class GenericEventOwnershipTest {

    @Test
    void serializesTheSamePayloadAndFiresOnlyThroughItsSuppliedOwner() {
        var receiving = mock(EventService.class);
        var other = mock(EventService.class);
        new ScopedEvent().fire(receiving);
        verify(receiving).fireEvent(argThat(event -> event.getName().equals("generic-scoped")
                && "{\"value\":\"payload\"}".equals(event.getContext().getProperty(GenericEvent.DATA))));
        verifyNoInteractions(other);
    }

    private static class ScopedEvent extends GenericEvent {
        private final String value = "payload";

        @Override
        public String getGenericType() {
            return "scoped";
        }
    }
}
