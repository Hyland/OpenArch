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
package com.hyland.openarch.async.tasks;

import java.util.List;
import java.util.function.Consumer;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.RepositoryException;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;
import com.hyland.openarch.common.xmap.registry.MapRegistry;
import com.hyland.openarch.common.xmap.registry.SingleRegistry;
import com.hyland.openarch.async.tasks.executors.BatchTaskExecution;

/** Provides Framework/CoreInstance access for legacy task-service construction and processors. */
public final class LegacyAsyncTasksRuntimeServices {

    private LegacyAsyncTasksRuntimeServices() {
    }

    public static BatchTaskExecution batchExecution() {
        return new BatchTaskExecution(() -> getService(TaskService.class),
                LegacyAsyncTasksRuntimeServices::getCoreSession,
                LegacyAsyncTasksRuntimeServices::loginUserOrSystem, LegacyAsyncTasksRuntimeServices::doPrivileged);
    }

    public static <T> T getService(Class<T> serviceType) {
        return Framework.getService(serviceType);
    }

    public static TaskRunnerDescriptor getTasksRunnerContribution() {
        SingleRegistry registry = (SingleRegistry) Framework.getRuntime().getComponentManager()
                .getExtensionPointRegistry(TaskServiceImpl.NAME, TaskServiceImpl.XP_TASKS_RUNNER)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown registry for extension point '%s--%s'".formatted(TaskServiceImpl.NAME, TaskServiceImpl.XP_TASKS_RUNNER)));
        return (TaskRunnerDescriptor) registry.getContribution()
                .orElseThrow(() -> new RepositoryException("No Async Tasks runner has been defined"));
    }

    public static List<TaskProcessorDescriptor> getTaskProcessorContributions() {
        MapRegistry registry = (MapRegistry) Framework.getRuntime().getComponentManager()
                .getExtensionPointRegistry(TaskServiceImpl.NAME, TaskServiceImpl.XP_TASKS)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown registry for extension point '%s--%s'".formatted(TaskServiceImpl.NAME, TaskServiceImpl.XP_TASKS)));
        return registry.getContributionValues();
    }

    public static LoginContext loginUserOrSystem(String username) throws LoginException {
        return Framework.loginUserOrSystem(username);
    }

    public static CoreSession getCoreSession(String repository) {
        return CoreInstance.getCoreSession(repository);
    }

    public static CoreSession getSystemCoreSession(String repository) {
        return CoreInstance.getCoreSessionSystem(repository);
    }

    public static void doPrivileged(String repository, Consumer<CoreSession> operation) {
        CoreInstance.doPrivileged(repository, operation);
    }

}
