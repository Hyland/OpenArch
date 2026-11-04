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

import com.hyland.openarch.common.xmap.registry.Registry;
import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.event.raiser.DocumentEventSenderService;
import com.hyland.openarch.runtime.RuntimeMessage;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;

/** Provides runtime services for legacy event-service and document-event contributions. */
public final class LegacyEventRuntimeServices {

    private LegacyEventRuntimeServices() {
    }

    public static DocumentEventSenderService sender() {
        return Framework.getService(DocumentEventSenderService.class);
    }

    public static EventService events() {
        return Framework.getService(EventService.class);
    }

    public static CoreSession systemSession(String repositoryName) {
        return CoreInstance.getCoreSessionSystem(repositoryName);
    }

    public static CoreSession systemSession(String repositoryName, String userId) {
        return CoreInstance.getCoreSessionSystem(repositoryName, userId);
    }

    public static LoginContext systemLogin() {
        return Framework.loginSystem();
    }

    public static void addMessage(RuntimeMessage message) {
        Framework.getRuntime().getMessageHandler().addMessage(message);
    }

    public static String property(String name) {
        return Framework.getProperty(name);
    }

    public static String property(String name, String defaultValue) {
        return Framework.getProperty(name, defaultValue);
    }

    public static boolean isTestModeSet() {
        return Framework.isTestModeSet();
    }

    public static <T extends Registry> T extensionRegistry(String component, String point) {
        return Framework.getRuntime()
                        .getComponentManager()
                        .<T> getExtensionPointRegistry(component, point)
                        .orElseThrow(() -> new IllegalArgumentException(
                                String.format("Unknown registry for extension point '%s--%s'", component, point)));
    }
}
