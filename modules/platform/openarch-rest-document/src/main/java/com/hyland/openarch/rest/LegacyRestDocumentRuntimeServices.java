/*
 * (C) Copyright 2026 Hyland (https://www.hyland.com/) and others.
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
package com.hyland.openarch.rest;

import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.runtime.api.Framework;

/** Provides runtime-backed dependencies for legacy REST document constructors. */
public final class LegacyRestDocumentRuntimeServices {

    private LegacyRestDocumentRuntimeServices() {
    }

    public static <T> T getService(Class<T> serviceType) {
        return Framework.getService(serviceType);
    }

    public static CoreSession getCoreSession(String repository) {
        return CoreInstance.getCoreSession(repository);
    }

    public static String getProperty(String key, String defaultValue) {
        return Framework.getProperty(key, defaultValue);
    }

    public static boolean isBooleanPropertyTrue(String key) {
        return Framework.isBooleanPropertyTrue(key);
    }

    public static boolean isInitialized() {
        return Framework.isInitialized();
    }
}
