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
package com.hyland.openarch.ecm.core.async.tasks;

import javax.security.auth.login.LoginException;

import com.hyland.openarch.async.tasks.TaskService;
import com.hyland.openarch.ecm.core.api.CoreInstance;
import com.hyland.openarch.ecm.core.api.CoreSession;
import com.hyland.openarch.runtime.api.Framework;
import com.hyland.openarch.runtime.api.login.LoginContext;

/** Provides Framework helpers for the legacy ACE-status task contribution. */
public class LegacyUpdateACEStatusTaskProcessor extends UpdateACEStatusTaskProcessor {

    public LegacyUpdateACEStatusTaskProcessor() {
    }

    @Override
    protected TaskService getTaskService() {
        return Framework.getService(TaskService.class);
    }

    @Override
    protected LoginContext loginUserOrSystem(String username) throws LoginException {
        return Framework.loginUserOrSystem(username);
    }

    @Override
    protected CoreSession getSession(String repositoryName) {
        return CoreInstance.getCoreSession(repositoryName);
    }
}
