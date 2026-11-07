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
package com.hyland.openarch.ecm.core.repository;

import java.util.List;
import java.util.Objects;

import com.hyland.openarch.ecm.core.api.CoreSessionAccess;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.runtime.cluster.ClusterService;

/** Preserves the installed compatibility initializer chain using supplied session access. */
public class LegacyRepositoryService extends RepositoryService {

    private final CoreSessionAccess sessions;

    public LegacyRepositoryService(RepositoryManager manager, ClusterService cluster, CoreSessionAccess sessions) {
        super(manager, cluster, LegacyRepositoryRuntimeServices.clusterStartDuration(), List.of(), sessions::loginSystem);
        this.sessions = Objects.requireNonNull(sessions);
    }

    @Override
    protected void doInitRepositories() {
        RepositoryInitializationHandler handler = RepositoryInitializationHandler.getInstance();
        if (handler == null) {
            return;
        }
        for (String name : getRepositoryNames()) {
            try (var login = sessions.loginSystem()) {
                handler.initializeRepository(sessions.getSession(name));
            }
        }
    }
}
