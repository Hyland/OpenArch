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
package com.hyland.openarch.runtime;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;

import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.services.event.Event;
import com.hyland.openarch.runtime.services.event.EventListener;
import com.hyland.openarch.runtime.services.event.EventService;
import com.hyland.openarch.runtime.services.event.LegacyRuntimeEventServices;

class LegacyRuntimeEventServicesTest {

    @Test
    void delegatesEventOperationsToTheLegacyService() {
        var service = mock(EventService.class);
        var event = new Event("topic", "id", this, null);
        var listener = mock(EventListener.class);

        try (var framework = mockStatic(Framework.class)) {
            framework.when(() -> Framework.getService(EventService.class)).thenReturn(service);

            LegacyRuntimeEventServices.send(event);
            LegacyRuntimeEventServices.addListener("topic", listener);
            LegacyRuntimeEventServices.removeListener("topic", listener);

            verify(service).sendEvent(event);
            verify(service).addListener("topic", listener);
            verify(service).removeListener("topic", listener);
            framework.verify(() -> Framework.getService(EventService.class), times(3));
        }
    }
}
