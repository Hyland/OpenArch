/*
 * (C) Copyright 2016-2026 Hyland (https://www.hyland.com/).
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

import java.util.Objects;

import com.hyland.openarch.ecm.core.SessionImpl;
import com.hyland.openarch.ecm.core.CoreSessionServices;
import com.hyland.openarch.ecm.core.LegacyCoreSessionServices;
import com.hyland.openarch.ecm.core.api.repository.RepositoryManager;
import com.hyland.openarch.ecm.core.repository.RepositoryService;

/**
 * Implementation for the service managing the acquisition/release of {@link CoreSession} instances.
 *
 * @since 8.4
 */
public class CoreSessionServiceImpl implements CoreSessionService {

    private final RepositoryManager repositoryManager;

    private final CoreSessionServices services;

    public CoreSessionServiceImpl() {
        repositoryManager = null;
        services = null;
    }

    public CoreSessionServiceImpl(RepositoryManager repositoryManager, CoreSessionServices services) {
        this.repositoryManager = Objects.requireNonNull(repositoryManager);
        this.services = Objects.requireNonNull(services);
    }

    @Override
    public CoreSession createCoreSession(String repositoryName, RepositoryPrincipal principal) {
        if (services == null) {
            return new SessionImpl(repositoryName, principal);
        }
        String name = repositoryName == null ? repositoryManager.getDefaultRepositoryName() : repositoryName;
        return new SessionImpl(name, principal, services);
    }

    @Override
    public int getNumberOfOpenCoreSessions() {
        RepositoryService repositories = services == null ? LegacyCoreSessionServices.repositories()
                : services.repositories();
        return repositories.getActiveSessionsCount();
    }

}
