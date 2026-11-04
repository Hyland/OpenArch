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
package com.hyland.openarch.ecm.core.api;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.api.security.AdministratorGroupsProvider;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.runtime.kv.KeyValueService;

/** Provides Framework services for core API compatibility paths. */
public final class LegacyCoreApiRuntimeServices {

    private LegacyCoreApiRuntimeServices() {
    }

    public static KeyValueService keyValues() {
        return Framework.getService(KeyValueService.class);
    }

    public static AdministratorGroupsProvider administratorGroups() {
        return Framework.getService(AdministratorGroupsProvider.class);
    }

    public static CoreSessionService coreSessions() {
        return Framework.getService(CoreSessionService.class);
    }

    public static CoreSession coreSession(String repositoryName) {
        return CoreInstance.getCoreSession(repositoryName);
    }

    public static String defaultRepositoryName() {
        return Framework.getService(RepositoryManager.class).getDefaultRepositoryName();
    }

    public static boolean isTestMode() {
        return Framework.isTestModeSet();
    }

    public static LoginContext loginSystem(String originatingUserId) {
        return Framework.loginSystem(originatingUserId);
    }

    public static void doPrivileged(Runnable operation) {
        Framework.doPrivileged(operation);
    }

    public static String property(String name) {
        return Framework.getProperty(name);
    }

    public static boolean isBooleanPropertyTrue(String name) {
        return Framework.isBooleanPropertyTrue(name);
    }

    public static String expandVars(String value) {
        return Framework.expandVars(value);
    }

    public static Duration durationProperty(String name, Duration defaultValue) {
        return Framework.getDurationProperty(name, defaultValue);
    }

    public static Optional<MapRegistry> extensionPointRegistry(String componentName, String extensionPoint) {
        return Framework.getRuntime().getComponentManager()
                        .<MapRegistry> getExtensionPointRegistry(componentName, extensionPoint);
    }

    public static File createTempFile(String prefix, String suffix) throws IOException {
        return Framework.createTempFile(prefix, suffix);
    }

    public static void trackFile(File file, Object marker) {
        Framework.trackFile(file, marker);
    }

    public static Path createTempDirectory(String prefix) throws IOException {
        return Framework.createTempDirectory(prefix);
    }

    public static Path createTempFilePath(String prefix, String suffix) throws IOException {
        return Framework.createTempFilePath(prefix, suffix);
    }
}
