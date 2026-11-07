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
package com.hyland.openarch.async.tasks.executors;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.async.tasks.TaskProcessorServices;
import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.runtime.api.login.LoginContext;

/** Explicit execution scopes shared by domain batch processors and their legacy adapters. */
public record BatchTaskExecution(Supplier<TaskService> tasks, Function<String, CoreSession> sessions, Login login,
        BiConsumer<String, Consumer<CoreSession>> privileged) {

    public BatchTaskExecution {
        Objects.requireNonNull(tasks);
        Objects.requireNonNull(sessions);
        Objects.requireNonNull(login);
        Objects.requireNonNull(privileged);
    }

    public static BatchTaskExecution from(TaskProcessorServices services) {
        Objects.requireNonNull(services);
        return new BatchTaskExecution(services.tasks(), services.sessions()::getSession,
                services.sessions()::loginUserOrSystem, services.sessions()::doPrivileged);
    }

    public static BatchTaskExecution from(Supplier<TaskService> tasks, Supplier<CoreSessionAccess> sessions) {
        Objects.requireNonNull(sessions);
        return new BatchTaskExecution(tasks, repository -> sessions.get().getSession(repository),
                username -> sessions.get().loginUserOrSystem(username),
                (repository, operation) -> sessions.get().doPrivileged(repository, operation));
    }

    @FunctionalInterface
    public interface Login {
        LoginContext open(String username) throws LoginException;
    }
}
